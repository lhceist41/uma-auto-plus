// PL-R3 approval manifests: explicit drafting, explicit approval, revocation, and the staleness that
// keeps an approval from outliving the evidence it was granted on. Fixtures live in
// ./quarantineFixtures.ts.

import { approveManifest, draftApprovalManifest, latestManifests, markStaleIfInvalid, projectApprovedLedger, revokeManifest, validateApprovedManifest } from "../approvalManifest.ts"
import { batchEvidenceDigestOf } from "../quarantineBatch.ts"
import { applyApprovals, buildQuarantineLedger } from "../quarantineLedger.ts"
import type { AdvisorSnapshot, QuarantineLedger } from "../quarantineTypes.ts"
import { FP_A, FP_B, FP_CAND, FP_PEER_A, FP_PEER_B, DAY, eligible, peers, SHARED_CHARACTER, snapshotOf, statusOf, T0 } from "./quarantineFixtures.ts"

describe("PL-R3 approval manifests", () => {
    const SPECS = [eligible({ fp: FP_A }), eligible({ fp: FP_B }), ...peers()]
    const IDS = ["rs-1", "rs-2", "rs-3"]

    function ready(): { ledger: QuarantineLedger; snapshot: AdvisorSnapshot } {
        const snapshots = IDS.map((id, i) => snapshotOf(id, SPECS, { observedAt: T0 + i * DAY }))
        return { ledger: buildQuarantineLedger(snapshots), snapshot: snapshots[snapshots.length - 1] }
    }

    it("drafts, then approves only under an explicit command", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 + 4 * DAY })
        expect(draft.manifest?.humanApprovalStatus).toBe("DRAFT")
        expect(draft.manifest?.candidateKeys).toEqual([FP_A])
        expect(draft.manifest?.approvedAt).toBeNull()
        // A draft alone changes nothing about the ledger: no implicit approval anywhere.
        expect(statusOf(applyApprovals(ledger, [draft.manifest!]), FP_A)).toBe("MATURE")

        const approved = approveManifest({ manifest: draft.manifest!, ledger, snapshot, at: T0 + 5 * DAY })
        expect(approved.validation.verdict).toBe("VALID")
        expect(approved.manifest.humanApprovalStatus).toBe("APPROVED")
        expect(approved.manifest.approvedAt).toBe(T0 + 5 * DAY)
        expect(statusOf(applyApprovals(ledger, [approved.manifest]), FP_A)).toBe("APPROVED")
    })

    it("refuses to draft a batch that does not validate", () => {
        const { ledger, snapshot } = ready()
        const rare = [{ factorKey: "white:ONLY HERE", stars: 1 }]
        const bad = ["rs-1", "rs-2", "rs-3"].map((id, i) => snapshotOf(id, [eligible({ fp: FP_A, factors: rare }), eligible({ fp: FP_B, factors: rare }), ...peers()], { observedAt: T0 + i * DAY }))
        const badLedger = buildQuarantineLedger(bad)
        const draft = draftApprovalManifest({ ledger: badLedger, snapshot: bad[2], candidateKeys: [FP_A, FP_B], createdAt: T0 })
        expect(draft.manifest).toBeNull()
        expect(draft.validation.ok).toBe(false)
        // The good path still works, so the refusal is about the batch and not about the fixture.
        expect(draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 }).manifest).not.toBeNull()
    })

    it("marks a draft STALE instead of approving it when the evidence moved", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 + 4 * DAY }).manifest!
        const moved = ["rs-1", "rs-2", "rs-3", "rs-4"].map((id, i) => snapshotOf(id, i === 3 ? [eligible({ fp: FP_A, dominators: [FP_PEER_B] }), eligible({ fp: FP_B }), ...peers()] : SPECS, { observedAt: T0 + i * DAY }))
        const movedLedger = buildQuarantineLedger(moved)
        const attempt = approveManifest({ manifest: draft, ledger: movedLedger, snapshot: moved[3], at: T0 + 5 * DAY })
        expect(attempt.validation.verdict).not.toBe("VALID")
        expect(attempt.validation.reasons).toContain("EVIDENCE_DIGEST_CHANGED")
        expect(attempt.manifest.humanApprovalStatus).toBe("STALE")
        expect(attempt.manifest.approvedAt).toBeNull()
    })

    it("stales an already-approved manifest once the roster changes underneath it", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 + 4 * DAY }).manifest!
        const approved = approveManifest({ manifest: draft, ledger, snapshot, at: T0 + 5 * DAY }).manifest
        expect(approved.humanApprovalStatus).toBe("APPROVED")

        const later = [...IDS, "rs-4"].map((id, i) => snapshotOf(id, i === 3 ? [eligible({ fp: FP_B }), ...peers()] : SPECS, { observedAt: T0 + i * DAY }))
        const laterLedger = buildQuarantineLedger(later)
        const verdict = validateApprovedManifest({ manifest: approved, ledger: laterLedger, snapshot: later[3] })
        expect(verdict.verdict).toBe("BLOCKED")
        expect(verdict.reasons).toContain("CANDIDATE_ABSENT")
        expect(markStaleIfInvalid({ manifest: approved, ledger: laterLedger, snapshot: later[3] }, T0 + 6 * DAY).manifest.humanApprovalStatus).toBe("STALE")
    })

    it("approval revalidation applies the current candidate guard despite a mature ledger", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 }).manifest!
        const approved = approveManifest({ manifest: draft, ledger, snapshot, at: T0 + DAY }).manifest
        const current = snapshotOf("rs-3", [eligible({ fp: FP_A, favoriteState: "unknown" }), eligible({ fp: FP_B }), ...peers()], { observedAt: T0 + 2 * DAY })
        const validation = validateApprovedManifest({ manifest: approved, ledger, snapshot: current })
        expect(validation.verdict).not.toBe("VALID")
        expect(validation.reasons).toContain("BATCH_VALIDATION_FAILED")
        expect(validation.batchValidation?.rejections.map((rejection) => rejection.reason)).toContain("CANDIDATE_CURRENTLY_INELIGIBLE")
    })

    it("revokes, and a revoked manifest binds nothing", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 + 4 * DAY }).manifest!
        const approved = approveManifest({ manifest: draft, ledger, snapshot, at: T0 + 5 * DAY }).manifest
        const revoked = revokeManifest(approved, T0 + 6 * DAY)
        expect(revoked.humanApprovalStatus).toBe("REVOKED")
        expect(revoked.revokedAt).toBe(T0 + 6 * DAY)
        expect(revoked.history.map((h) => h.to)).toEqual(["DRAFT", "APPROVED", "REVOKED"])
        expect(statusOf(applyApprovals(ledger, [revoked]), FP_A)).toBe("MATURE")
        expect(validateApprovedManifest({ manifest: revoked, ledger, snapshot }).reasons).toContain("MANIFEST_NOT_ACTIONABLE")
    })

    it("binds an approval to one exact batch, not to a candidate name", () => {
        const { ledger, snapshot } = ready()
        const single = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 }).manifest!
        const pair = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A, FP_B], createdAt: T0 }).manifest!
        expect(single.approvalId).not.toBe(pair.approvalId)
        expect(single.batchEvidenceDigest).not.toBe(pair.batchEvidenceDigest)
        expect(batchEvidenceDigestOf(snapshot, [FP_A, FP_B])).toBe(batchEvidenceDigestOf(snapshot, [FP_B, FP_A]))
    })

    it("collapses an append-only manifest log to the latest state per approval id", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 }).manifest!
        const approved = approveManifest({ manifest: draft, ledger, snapshot, at: T0 + DAY }).manifest
        const revoked = revokeManifest(approved, T0 + 2 * DAY)
        const latest = latestManifests([draft, approved, revoked])
        expect(latest).toHaveLength(1)
        expect(latest[0].humanApprovalStatus).toBe("REVOKED")
    })

    it("does not project a stale approved manifest onto a candidate that re-matured on different evidence", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 + 4 * DAY }).manifest!
        const approved = approveManifest({ manifest: draft, ledger, snapshot, at: T0 + 5 * DAY }).manifest
        expect(statusOf(applyApprovals(ledger, [approved]), FP_A)).toBe("APPROVED")

        // Three new snapshots with changed semantic evidence re-mature FP_A under a new digest.
        const changedSpecs = [eligible({ fp: FP_A, dominators: [FP_PEER_B] }), eligible({ fp: FP_B }), ...peers()]
        const rematuredSnapshots = [
            ...IDS.map((id, i) => snapshotOf(id, SPECS, { observedAt: T0 + i * DAY })),
            ...["rs-4", "rs-5", "rs-6"].map((id, i) => snapshotOf(id, changedSpecs, { observedAt: T0 + (i + 3) * DAY })),
        ]
        const rematuredLedger = buildQuarantineLedger(rematuredSnapshots)
        expect(statusOf(rematuredLedger, FP_A)).toBe("MATURE")
        expect(validateApprovedManifest({ manifest: approved, ledger: rematuredLedger, snapshot: rematuredSnapshots[5] }).reasons).toContain("EVIDENCE_DIGEST_CHANGED")
        expect(statusOf(applyApprovals(rematuredLedger, [approved]), FP_A)).toBe("MATURE")
    })

    it("does not partially project a multi-candidate manifest when one member drifts", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A, FP_B], createdAt: T0 + 4 * DAY }).manifest!
        const approved = approveManifest({ manifest: draft, ledger, snapshot, at: T0 + 5 * DAY }).manifest
        const projected = applyApprovals(ledger, [approved])
        expect(statusOf(projected, FP_A)).toBe("APPROVED")
        expect(statusOf(projected, FP_B)).toBe("APPROVED")

        // FP_A stays MATURE with its original digest while FP_B shifts evidence.
        const driftedSpecs = [eligible({ fp: FP_A }), eligible({ fp: FP_B, dominators: [FP_PEER_B] }), ...peers()]
        const driftedSnapshots = [
            ...IDS.map((id, i) => snapshotOf(id, SPECS, { observedAt: T0 + i * DAY })),
            snapshotOf("rs-4", driftedSpecs, { observedAt: T0 + 3 * DAY }),
        ]
        const driftedLedger = buildQuarantineLedger(driftedSnapshots)
        expect(statusOf(driftedLedger, FP_A)).toBe("MATURE")
        expect(statusOf(driftedLedger, FP_B)).toBe("QUARANTINED")
        const afterDrift = applyApprovals(driftedLedger, [approved])
        expect(statusOf(afterDrift, FP_A)).toBe("MATURE")
        expect(statusOf(afterDrift, FP_B)).toBe("QUARANTINED")
    })

    it("does not project an approved manifest after the roster size changes under it", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 + 4 * DAY }).manifest!
        const approved = approveManifest({ manifest: draft, ledger, snapshot, at: T0 + 5 * DAY }).manifest

        const expandedSpecs = [...SPECS, { fp: FP_CAND }]
        const expandedSnapshots = [
            ...IDS.map((id, i) => snapshotOf(id, SPECS, { observedAt: T0 + i * DAY })),
            snapshotOf("rs-4", expandedSpecs, { observedAt: T0 + 3 * DAY }),
        ]
        const expandedLedger = buildQuarantineLedger(expandedSnapshots)
        expect(statusOf(expandedLedger, FP_A)).toBe("MATURE")
        expect(validateApprovedManifest({ manifest: approved, ledger: expandedLedger, snapshot: expandedSnapshots[3] }).reasons).toContain("BATCH_DIGEST_CHANGED")
        expect(statusOf(applyApprovals(expandedLedger, [approved]), FP_A)).toBe("MATURE")
    })

    it("refuses to project a malformed manifest carrying duplicate candidate keys", () => {
        const { ledger, snapshot } = ready()
        const draft = draftApprovalManifest({ ledger, snapshot, candidateKeys: [FP_A], createdAt: T0 + 4 * DAY }).manifest!
        const approved = approveManifest({ manifest: draft, ledger, snapshot, at: T0 + 5 * DAY }).manifest
        const duplicated = {
            ...approved,
            candidateKeys: [FP_A, FP_A],
            candidateRefs: [approved.candidateRefs[0], approved.candidateRefs[0]],
            candidateEvidenceDigests: [approved.candidateEvidenceDigests[0], approved.candidateEvidenceDigests[0]],
        }
        expect(statusOf(applyApprovals(ledger, [duplicated]), FP_A)).toBe("MATURE")
    })

    it("does not project APPROVED once the last outside carrier of a batch factor is gone", () => {
        const shared = [{ factorKey: "white:SHARED_RECOVERY", stars: 2 }]
        const beforeSpecs = [
            eligible({ fp: FP_A, dominators: [FP_PEER_B], factors: shared }),
            eligible({ fp: FP_B, dominators: [FP_PEER_B], factors: shared }),
            { fp: FP_PEER_A, character: SHARED_CHARACTER, factors: shared },
            { fp: FP_PEER_B, character: SHARED_CHARACTER, factors: [{ factorKey: "stat:SPEED", stars: 3 }] },
        ]
        const beforeSnapshots = IDS.map((id, i) => snapshotOf(id, beforeSpecs, { observedAt: T0 + i * DAY }))
        const beforeLedger = buildQuarantineLedger(beforeSnapshots)
        const beforeLatest = beforeSnapshots[beforeSnapshots.length - 1]

        const draft = draftApprovalManifest({ ledger: beforeLedger, snapshot: beforeLatest, candidateKeys: [FP_A, FP_B], createdAt: T0 + 4 * DAY }).manifest!
        const approved = approveManifest({ manifest: draft, ledger: beforeLedger, snapshot: beforeLatest, at: T0 + 5 * DAY }).manifest

        const validProjection = projectApprovedLedger(beforeLedger, [approved], beforeLatest)
        expect(statusOf(validProjection, FP_A)).toBe("APPROVED")
        expect(statusOf(validProjection, FP_B)).toBe("APPROVED")
        expect(validProjection.counts.APPROVED).toBe(2)

        // Replace the outside peer 1-for-1 with a Veteran lacking the shared factor: rosterSize and batch members' digests stay identical.
        const afterSpecs = [
            eligible({ fp: FP_A, dominators: [FP_PEER_B], factors: shared }),
            eligible({ fp: FP_B, dominators: [FP_PEER_B], factors: shared }),
            { fp: FP_CAND, character: SHARED_CHARACTER, factors: [{ factorKey: "stat:SPEED", stars: 3 }] },
            { fp: FP_PEER_B, character: SHARED_CHARACTER, factors: [{ factorKey: "stat:SPEED", stars: 3 }] },
        ]
        const afterSnapshots = [...beforeSnapshots, snapshotOf("rs-4", afterSpecs, { observedAt: T0 + 3 * DAY })]
        const afterLedger = buildQuarantineLedger(afterSnapshots)
        const afterLatest = afterSnapshots[afterSnapshots.length - 1]

        expect(statusOf(afterLedger, FP_A)).toBe("MATURE")
        expect(statusOf(afterLedger, FP_B)).toBe("MATURE")
        // Plain ledger-only projection cannot see outside-peer turnover when rosterSize and member digests hold steady.
        expect(statusOf(applyApprovals(afterLedger, [approved]), FP_A)).toBe("APPROVED")
        expect(statusOf(applyApprovals(afterLedger, [approved]), FP_B)).toBe("APPROVED")

        const validation = validateApprovedManifest({ manifest: approved, ledger: afterLedger, snapshot: afterLatest })
        expect(validation.verdict).toBe("BLOCKED")
        expect(validation.reasons).toContain("BATCH_VALIDATION_FAILED")
        expect(validation.batchValidation?.rejections.map((r) => r.reason)).toContain("BATCH_REMOVES_LAST_FACTOR_CARRIER")

        const staleProjection = projectApprovedLedger(afterLedger, [approved], afterLatest)
        expect(statusOf(staleProjection, FP_A)).toBe("MATURE")
        expect(statusOf(staleProjection, FP_B)).toBe("MATURE")
        expect(staleProjection.counts.APPROVED).toBe(0)

        // Fails closed when snapshot is missing, older, or shares a scan id with a different digest.
        expect(statusOf(projectApprovedLedger(beforeLedger, [approved], null), FP_A)).toBe("MATURE")
        expect(statusOf(projectApprovedLedger(beforeLedger, [approved], beforeSnapshots[0]), FP_A)).toBe("MATURE")
        const sameIdDifferentDigest = snapshotOf(beforeLatest.snapshotId, afterSpecs, { observedAt: T0 + 2 * DAY })
        expect(sameIdDifferentDigest.digest).not.toBe(beforeLatest.digest)
        expect(statusOf(projectApprovedLedger(beforeLedger, [approved], sameIdDifferentDigest), FP_A)).toBe("MATURE")
    })
})
