import fs from "node:fs"
import path from "node:path"
import React, { useState } from "react"
import { transformSync } from "@babel/core"
// eslint-disable-next-line @typescript-eslint/no-require-imports
const TestRenderer = require("react-test-renderer") as {
    create: (el: React.ReactElement) => { root: any; update: (el: React.ReactElement) => void; unmount: () => void }
    act: (cb: () => void | Promise<void>) => any
}
const { act } = TestRenderer
import type { Settings } from "../../context/BotStateContext"
import {
    applyCustomPresetToSettings,
    createCustomPresetBaseline,
    parseAndValidateCustomPresetImport,
    serializeCustomPresetExport,
    toCustomPresetKey,
    type CustomPreset,
} from "../customPresets"
import { bumpSettingsRevision } from "../launchConfig"
import * as rotationSnapshots from "../rotationSnapshots"
import * as customPresetsLib from "../customPresets"

jest.mock("react-native", () => ({}))
jest.mock("react-native-css-interop", () => {
    const actualReact = jest.requireActual("react")
    return {
        createInteropElement: actualReact.createElement,
    }
})
jest.mock("react-native-css-interop/jsx-runtime", () => jest.requireActual("react/jsx-runtime"))
jest.mock("../settingsDb", () => ({ settingsDb: null }))

// Silence React 19 act() environment warning in Node Jest.
;(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true

const SRC_ROOT = path.resolve(__dirname, "../..")

/** Creates a minimal React host component wrapper so react-test-renderer can inspect props and fire handlers. */
function host(name: string): React.FC<any> {
    const Comp: React.FC<any> = ({ children, ...props }) => React.createElement(name, props, children)
    Comp.displayName = name
    return Comp
}

const MockTextInput = host("TextInput")
const MockTouchableOpacity = host("TouchableOpacity")
const MockText = host("Text")
const MockView = host("View")
const MockScrollView = host("ScrollView")
const MockModal: React.FC<any> = ({ visible, children, ...props }) => (visible ? React.createElement("Modal", props, children) : null)
const MockSectionList: React.FC<any> = ({ sections = [], renderItem, renderSectionHeader, ListEmptyComponent }) => {
    const items: React.ReactNode[] = []
    if (sections.length === 0 && ListEmptyComponent) return React.createElement("SectionList", null, ListEmptyComponent)
    sections.forEach((section: any, sIdx: number) => {
        if (renderSectionHeader) items.push(React.createElement("SectionHeader", { key: `h-${sIdx}` }, renderSectionHeader({ section })))
        ;(section.data ?? []).forEach((item: any, iIdx: number) => {
            items.push(React.createElement("SectionItem", { key: `i-${sIdx}-${iIdx}` }, renderItem({ item, index: iIdx, section })))
        })
    })
    return React.createElement("SectionList", null, items)
}

function collectText(node: { children: Array<string | { children: any[] }> }): string {
    const parts: string[] = []
    for (const child of node.children) {
        if (typeof child === "string") {
            parts.push(child)
        } else {
            parts.push(collectText(child))
        }
    }
    return parts.join("")
}

/**
 * Compiles and executes a real TSX component file from `src/` using Babel's React + TypeScript
 * presets with explicit dependency overrides (mirroring `settingsRoutineSave.test.ts` so screen
 * behavior is tested directly without touching Jest's Node transform config).
 */
function loadTsxModule(relPathFromSrc: string, overrides: Record<string, unknown>) {
    const absPath = path.join(SRC_ROOT, relPathFromSrc)
    const source = fs.readFileSync(absPath, "utf8")
    const transformed = transformSync(source, {
        configFile: false,
        babelrc: false,
        presets: [
            ["@babel/preset-env", { targets: { node: "current" } }],
            ["@babel/preset-react", { runtime: "automatic" }],
            "@babel/preset-typescript",
        ],
        filename: absPath,
    })!.code!

    const moduleObj: { exports: Record<string, any> } = { exports: {} }
    const baseDir = path.dirname(absPath)

    const wrapOverride = (val: unknown) => {
        if (val && typeof val === "object" && Object.hasOwn(val, "default") && !Object.hasOwn(val, "__esModule")) {
            return { __esModule: true, ...(val as Record<string, unknown>) }
        }
        return val
    }

    const customRequire = (specifier: string): any => {
        if (Object.hasOwn(overrides, specifier)) return wrapOverride(overrides[specifier])
        if (specifier.startsWith(".")) {
            const resolvedRel = path.relative(SRC_ROOT, path.resolve(baseDir, specifier)).replace(/\\/g, "/")
            if (Object.hasOwn(overrides, resolvedRel)) return wrapOverride(overrides[resolvedRel])
            if (Object.hasOwn(overrides, `./${resolvedRel}`)) return wrapOverride(overrides[`./${resolvedRel}`])
        }
        return require(specifier.startsWith(".") ? path.resolve(baseDir, specifier) : specifier)
    }

    const fn = new Function("require", "module", "exports", transformed)
    fn(customRequire, moduleObj, moduleObj.exports)
    return moduleObj.exports
}

const iconStub = new Proxy(
    {},
    {
        get: (_target, prop) => host(`Icon_${String(prop)}`),
    }
)

function makeThemeStub() {
    return {
        useTheme: () => ({
            isDark: false,
            colors: {
                background: "#fff",
                foreground: "#111",
                border: "#ccc",
                muted: "#eee",
                primary: "#2563eb",
                warningBg: "#fef3c7",
                warningBorder: "#f59e0b",
                warningText: "#92400e",
                card: "#fff",
                secondary: "#ddd",
                destructive: "#dc2626",
            },
        }),
    }
}

function makeBaseSettings(): Settings {
    const baseline = createCustomPresetBaseline()
    return {
        ...baseline,
        general: {
            ...baseline.general,
            scenario: "Grandmasters",
            appliedPresetTrainee: "",
            appliedPresetTraineeExcludes: "",
            appliedRotationSupportDeckIndex: 0,
            appliedRotationPreferredBorrowName: "",
            settingsRevision: 1,
        },
        racing: {
            ...baseline.racing,
            appliedRacingSnapshot: "",
            alarmClockPolicy: "G1Only",
        },
        misc: {
            enableSettingsDisplay: false,
            formattedSettingsString: "",
            enableMessageIdDisplay: false,
            currentProfileName: "",
            messageLogFontSize: 8,
            overlayButtonSizeDP: 40,
            recordDecisionData: true,
            collectDailyRewards: false,
            enableClubItemRequest: false,
            clubRequestItem: "Lowest held Winner's Sash",
            buyDailySales: false,
            enableDailyLegendRace: false,
            dailyLegendRaceLegend: "First legend that can still unlock a star",
        },
        miscDailyRace: { ensureMultiRaceOn: true, targetRace: "Moonlight Sho", targetDifficulty: "VERY_HARD" },
        miscTeamTrials: { opponentPick: "BOTTOM", maxMatchesPerSession: 5 },
        debug: { enableDebugMode: false, hostInputPairingCode: "" },
        discord: { enableDiscordNotifications: false, discordToken: "", discordUserID: "" },
        runQueue: {
            enableRunQueue: true,
            totalRuns: 3,
            delayBetweenRunsSeconds: 15,
            maxRuntimePerRunMinutes: 180,
            stopOnError: false,
            reuseLastLaunchSetup: true,
            autoFillSupports: false,
            supportDeckIndex: 0,
            enableEventBoost: false,
            enableLegacyIncludeGuests: false,
            enableLineageCapture: false,
            enableTraineeRotation: true,
            switchEveryNRuns: 1,
            traineeRotation: [],
            enableSmartBorrow: false,
            enableTpRestoreWithItems: false,
            enableSparkReroll: false,
            enableBuildAwareLaunch: false,
        },
    } as unknown as Settings
}

function makePreset(overrides: Partial<CustomPreset> = {}): CustomPreset {
    return {
        id: "cp_zenno",
        schemaVersion: 1,
        name: "Zenno Pace Ace",
        traineeName: "Zenno Rob Roy",
        scenario: "Grandmasters",
        overrides: {
            general: { scenario: "Grandmasters" },
            training: { maximumFailureChance: 15 },
            racing: { enableRacingPlan: false, enableMandatoryRacingPlan: false, racingPlan: "" },
        },
        createdAt: "2026-12-20T00:00:00.000Z",
        updatedAt: "2026-12-20T00:00:00.000Z",
        ...overrides,
    }
}

describe("custom preset UI screens (behavioral component tests)", () => {
    let errorSpy: jest.SpyInstance
    beforeAll(() => {
        const origError = console.error
        errorSpy = jest.spyOn(console, "error").mockImplementation((...args: unknown[]) => {
            if (typeof args[0] === "string" && args[0].includes("react-test-renderer is deprecated")) return
            origError(...args)
        })
    })
    afterAll(() => {
        errorSpy.mockRestore()
    })
    it("RunQueueSettings lets the user delete characters and type [Outfit] prefixes in a single-trainee custom preset slot, reconciling only on blur", () => {
        const BotStateContext = React.createContext<any>(null)
        const zennoPreset = makePreset({ id: "cp_zenno", name: "Zenno Pace Ace", traineeName: "Zenno Rob Roy" })
        const stablePresets = [zennoPreset]
        const initialSettings = makeBaseSettings()
        initialSettings.runQueue.traineeRotation = [
            {
                inGameName: "Zenno Rob Roy",
                presetKey: toCustomPresetKey(zennoPreset.id),
                customPresetName: zennoPreset.name,
                scenario: "Grandmasters",
                excludeOutfits: [],
            },
        ]

        const mod = loadTsxModule("pages/RunQueueSettings/index.tsx", {
            "react-native": {
                View: MockView,
                ScrollView: MockScrollView,
                StyleSheet: { create: (s: any) => s },
                TextInput: MockTextInput,
                Text: MockText,
                TouchableOpacity: MockTouchableOpacity,
            },
            "lucide-react-native": iconStub,
            "context/ThemeContext": makeThemeStub(),
            "context/BotStateContext": { BotStateContext, defaultSettings: makeBaseSettings() },
            "components/CustomSlider": { default: host("CustomSlider") },
            "components/CustomCheckbox": { default: host("CustomCheckbox") },
            "components/CustomSelect": { default: host("CustomSelect") },
            "components/PresetPicker": { default: host("PresetPicker") },
            "components/CustomButton": { default: host("CustomButton") },
            "components/CustomTitle": { default: host("CustomTitle") },
            "components/PageHeader": { default: host("PageHeader") },
            "components/WarningContainer": { default: host("WarningContainer") },
            "data/characterPresets": { avoidAdvisoryFor: () => null },
            "lib/customPresets": customPresetsLib,
            "lib/customPresetsStore": {
                useCustomPresets: () => stablePresets,
                useCustomPresetsHydrated: () => true,
            },
            "lib/rotationSnapshots": rotationSnapshots,
            "context/SearchPageContext": { SearchPageProvider: host("SearchPageProvider") },
            "hooks/usePerformanceLogging": { usePerformanceLogging: () => {} },
        })
        const RunQueueSettings = mod.default

        let latestSettings = initialSettings
        const Harness: React.FC = () => {
            const [settings, setSettingsState] = useState<Settings>(initialSettings)
            const setSettings = (next: Settings | ((prev: Settings) => Settings)) => {
                setSettingsState((prev) => {
                    const resolved = typeof next === "function" ? next(prev) : next
                    latestSettings = resolved
                    return resolved
                })
            }
            return React.createElement(BotStateContext.Provider, { value: { settings, setSettings } }, React.createElement(RunQueueSettings))
        }

        let tree!: ReturnType<typeof TestRenderer.create>
        act(() => {
            tree = TestRenderer.create(React.createElement(Harness))
        })

        const getInput = () => {
            const found = tree.root.findAllByType(MockTextInput).find((i: any) => i.props.placeholder === "e.g. [Kukulkan Warrior] El Condor Pasa")
            expect(found).toBeDefined()
            return found!
        }
        expect(getInput().props.value).toBe("Zenno Rob Roy")

        // Deleting a character must NOT snap back to "Zenno Rob Roy".
        act(() => {
            getInput().props.onChangeText("Zenno Rob Ro")
        })
        expect(getInput().props.value).toBe("Zenno Rob Ro")

        // Typing an [Outfit] prefix keystroke-by-keystroke must stick.
        for (const partial of ["[", "[Heroic", "[Heroic Author] ", "[Heroic Author] Zenno Rob Roy"]) {
            act(() => {
                getInput().props.onChangeText(partial)
            })
            expect(getInput().props.value).toBe(partial)
        }

        // Leaving the field preserves a valid same-character outfit prefix.
        act(() => {
            getInput().props.onBlur()
        })
        expect(getInput().props.value).toBe("[Heroic Author] Zenno Rob Roy")
        expect(latestSettings.runQueue.traineeRotation[0].inGameName).toBe("[Heroic Author] Zenno Rob Roy")

        // Clearing the field stays editable while focused, then reconciles back to the preset trainee on blur.
        act(() => {
            getInput().props.onChangeText("")
        })
        expect(getInput().props.value).toBe("")
        act(() => {
            getInput().props.onBlur()
        })
        expect(getInput().props.value).toBe("Zenno Rob Roy")
        expect(latestSettings.runQueue.traineeRotation[0].inGameName).toBe("Zenno Rob Roy")
    })

    it("Home really applies and flushes an overwritten custom preset when PresetPicker reports onAppliedPresetOverwritten", async () => {
        const BotStateContext = React.createContext<any>(null)
        const MessageLogContext = React.createContext<any>({ messageLog: [], addMessageToLog: () => {}, clearMessageLog: () => {} })

        const originalPreset = makePreset({
            id: "cp_ace",
            name: "Pace Ace",
            traineeName: "Zenno Rob Roy",
            overrides: {
                general: { scenario: "Grandmasters" },
                training: { maximumFailureChance: 20 },
                racing: { enableRacingPlan: false, enableMandatoryRacingPlan: false, racingPlan: "" },
            },
        })
        const overwrittenPreset = makePreset({
            id: "cp_ace",
            name: "Pace Ace",
            traineeName: "Kitasan Black (Crane's Ambition)",
            overrides: {
                general: { scenario: "Grandmasters" },
                training: { maximumFailureChance: 11 },
                racing: { enableRacingPlan: false, enableMandatoryRacingPlan: false, racingPlan: "" },
            },
            updatedAt: "2026-12-26T00:00:00.000Z",
        })

        const initialSettings = applyCustomPresetToSettings(makeBaseSettings(), originalPreset)
        initialSettings.runQueue.traineeRotation = [
            {
                inGameName: "Zenno Rob Roy",
                presetKey: toCustomPresetKey(originalPreset.id),
                customPresetName: originalPreset.name,
                scenario: "Grandmasters",
            },
        ]

        const flushed: Settings[] = []
        let capturedPickerProps: any = null
        const CapturingPresetPicker: React.FC<any> = (props) => {
            capturedPickerProps = props
            return React.createElement("PresetPickerStub", props)
        }

        const mod = loadTsxModule("pages/Home/index.tsx", {
            "expo-application": { nativeApplicationVersion: "1.10.4" },
            "react-native": {
                Alert: { alert: jest.fn() },
                Animated: {
                    Value: class {
                        constructor(public v: number) {}
                        setValue(next: number) {
                            this.v = next
                        }
                    },
                    timing: () => ({ start: () => {} }),
                    loop: () => ({ start: () => {}, stop: () => {} }),
                    sequence: () => ({}),
                    View: MockView,
                },
                AppState: { addEventListener: () => ({ remove: () => {} }) },
                DeviceEventEmitter: { addListener: () => ({ remove: () => {} }) },
                StyleSheet: { create: (s: any) => s },
                TouchableOpacity: MockTouchableOpacity,
                View: MockView,
                NativeModules: {
                    StartModule: new Proxy(
                        {
                            getDeviceDimensions: async () => ({ width: 1080, height: 1920, dpi: 420 }),
                            getSessionState: async () => ({ armed: false, botRunning: false }),
                            getServiceRunningState: async () => ({ mediaProjectionRunning: false, botRunning: false }),
                            getInterruptedQueueState: async () => ({ currentRun: 1, totalRuns: 3, ageMinutes: 5, phase: "paused", identity: null }),
                            getLastSessionSummary: async () => null,
                            getWriteSecureSettingsStatus: async () => true,
                            getAccessibilityStatus: async () => ({ enabled: true, connected: true }),
                            getStopAfterCareer: async () => false,
                            clearInterruptedQueueState: jest.fn(),
                        } as Record<string, unknown>,
                        {
                            get(target, prop) {
                                if (typeof prop === "string" && prop in target) return target[prop]
                                return async () => null
                            },
                        }
                    ),
                },
            },
            "react-native-paper": { Snackbar: host("Snackbar") },
            "@react-navigation/native": { useNavigation: () => ({ navigate: jest.fn() }) },
            "lucide-react-native": iconStub,
            "components/MessageLog": { default: host("MessageLog") },
            "components/ui/text": { Text: MockText },
            "components/ui/alert-dialog": {
                AlertDialog: host("AlertDialog"),
                AlertDialogAction: host("AlertDialogAction"),
                AlertDialogCancel: host("AlertDialogCancel"),
                AlertDialogContent: host("AlertDialogContent"),
                AlertDialogDescription: host("AlertDialogDescription"),
                AlertDialogFooter: host("AlertDialogFooter"),
                AlertDialogHeader: host("AlertDialogHeader"),
                AlertDialogTitle: host("AlertDialogTitle"),
            },
            "components/ui/tooltip": {
                Tooltip: host("Tooltip"),
                TooltipContent: host("TooltipContent"),
                TooltipTrigger: host("TooltipTrigger"),
            },
            "components/PageHeader": { default: host("PageHeader") },
            "components/SelectButton": { default: host("SelectButton") },
            "components/PresetPicker": { default: CapturingPresetPicker },
            "components/StarAskDialog": { default: host("StarAskDialog") },
            "components/WhatsNewDialog": { default: host("WhatsNewDialog") },
            "context/BotStateContext": { BotStateContext },
            "context/MessageLogContext": { MessageLogContext },
            "context/ThemeContext": makeThemeStub(),
            "context/SettingsContext": {
                useSettings: () => ({
                    saveSettingsImmediate: async () => {},
                    flushAndVerifyLaunchConfig: async (next: Settings) => {
                        flushed.push(next)
                        return {
                            ok: true,
                            persisted: {
                                trainee: next.general.appliedPresetTrainee,
                                revision: next.general.settingsRevision,
                                hash: "verified",
                            },
                        }
                    },
                    prepareTraineeRotation: async () => [],
                }),
            },
            "hooks/usePerformanceLogging": { usePerformanceLogging: () => {} },
            "hooks/useStarAsk": { useStarAsk: () => ({ open: false, dismiss: () => {}, noteReport: () => {} }) },
            "hooks/useWhatsNew": { useWhatsNew: () => ({ status: "idle", open: false, dismiss: () => {} }) },
            "hooks/useKeyboardHeight": { useKeyboardHeight: () => 0 },
            "hooks/useBugReport": { useBugReport: () => ({ shareBugReport: () => {}, saveBugReportToPhone: () => {}, isPreparing: false }) },
            "data/characterPresets": { avoidAdvisoryFor: () => null, characterPresets: [], trainerAdvisories: {} },
            "data/presetMeta": { presetCharacter: (n: string) => n },
            "lib/logger": { logWithTimestamp: () => {}, logErrorWithTimestamp: () => {} },
            "lib/customPresets": customPresetsLib,
            "lib/customPresetsStore": {
                customPresetsStore: { getById: async () => overwrittenPreset },
                useCustomPresets: () => [overwrittenPreset],
                useCustomPresetsHydrated: () => true,
            },
            "lib/rotationSnapshots": rotationSnapshots,
            "lib/launchConfig": {
                bumpSettingsRevision,
                createSingleFlight: () => ({ run: (fn: any) => fn(), cancel: () => {} }),
                isSameQueue: () => true,
                rowsFromSettingsObject: () => ({}),
            },
        })
        const Home = mod.default

        let latestSettings = initialSettings
        const Harness: React.FC = () => {
            const [settings, setSettingsState] = useState<Settings>(initialSettings)
            const setSettings = (next: Settings | ((prev: Settings) => Settings)) => {
                setSettingsState((prev) => {
                    const resolved = typeof next === "function" ? next(prev) : next
                    latestSettings = resolved
                    return resolved
                })
            }
            return React.createElement(
                BotStateContext.Provider,
                {
                    value: {
                        settings,
                        setSettings,
                        isReady: true,
                        readyStatus: true,
                        setReadyStatus: jest.fn(),
                        appName: "UMA Auto+",
                        setAppName: jest.fn(),
                        appVersion: "1.10.4",
                        setAppVersion: jest.fn(),
                    },
                },
                React.createElement(Home)
            )
        }

        await act(async () => {
            TestRenderer.create(React.createElement(Harness))
            await Promise.resolve()
        })

        expect(capturedPickerProps).not.toBeNull()
        expect(capturedPickerProps.hasPausedQueue).toBe(true)
        expect(typeof capturedPickerProps.onAppliedPresetOverwritten).toBe("function")

        const reconciledRotation: rotationSnapshots.RotationEntry[] = [
            {
                inGameName: "[Crane's Ambition] Kitasan Black",
                presetKey: toCustomPresetKey(overwrittenPreset.id),
                customPresetName: overwrittenPreset.name,
                scenario: "Grandmasters",
                excludeOutfits: [],
            },
        ]

        // Invoke Home's real callback; if the apply step were removed from Home, these assertions fail.
        await act(async () => {
            await capturedPickerProps.onAppliedPresetOverwritten(overwrittenPreset, reconciledRotation)
        })

        expect(flushed).toHaveLength(1)
        expect(latestSettings.training.maximumFailureChance).toBe(11)
        expect(latestSettings.general.appliedPresetTrainee).toBe("[Crane's Ambition] Kitasan Black")
        expect(latestSettings.general.settingsRevision).toBeGreaterThan(initialSettings.general.settingsRevision)
        expect(latestSettings.runQueue.traineeRotation[0].inGameName).toBe("[Crane's Ambition] Kitasan Black")
        expect(flushed[0].training.maximumFailureChance).toBe(11)
        expect(flushed[0].general.appliedPresetTrainee).toBe("[Crane's Ambition] Kitasan Black")
    })

    it("PresetPicker warns when deleting a custom preset used by a paused queue and omits the extra sentence otherwise", () => {
        const BotStateContext = React.createContext<any>(null)
        const alertMock = jest.fn()
        const zennoPreset = makePreset({ id: "cp_paused", name: "Paused Ace", traineeName: "Zenno Rob Roy" })

        const mod = loadTsxModule("components/PresetPicker/index.tsx", {
            "react-native": {
                Alert: { alert: alertMock },
                Modal: MockModal,
                NativeModules: { StartModule: {} },
                SectionList: MockSectionList,
                TextInput: MockTextInput,
                TouchableOpacity: MockTouchableOpacity,
                View: MockView,
            },
            "lucide-react-native": iconStub,
            "components/ui/text": { Text: MockText },
            "react-native-safe-area-context": { useSafeAreaInsets: () => ({ top: 0, bottom: 0, left: 0, right: 0 }) },
            "context/BotStateContext": { BotStateContext },
            "context/SettingsContext": { useSettings: () => ({ flushAndVerifyLaunchConfig: async () => ({ ok: true }) }) },
            "context/ThemeContext": makeThemeStub(),
            "hooks/useKeyboardHeight": { useKeyboardHeight: () => 0 },
            "data/characterPresets": { avoidAdvisoryFor: () => null, characterPresets: [], trainerAdvisories: {} },
            "data/presetMeta": { presetCharacter: (n: string) => n, presetOutfit: () => "", presetValidation: () => undefined },
            "lib/customPresets": customPresetsLib,
            "lib/customPresetsStore": {
                customPresetsStore: { delete: jest.fn(), getSnapshot: () => [zennoPreset], getAll: async () => [zennoPreset] },
                useCustomPresets: () => [zennoPreset],
            },
            "lib/launchConfig": { bumpSettingsRevision },
            "lib/logger": { logErrorWithTimestamp: () => {} },
            "lib/rotationSnapshots": rotationSnapshots,
            "lib/uiPrefs": { useFavoritePresets: () => [[], jest.fn()] },
            "components/PresetPicker/customPresetFiles": { pickCustomPresetJsonFile: jest.fn(), promptCustomPresetExport: jest.fn() },
            "components/PresetPicker/CustomPresetImportModal": { default: host("CustomPresetImportModal") },
            "components/PresetPicker/SaveCustomPresetModal": { default: host("SaveCustomPresetModal") },
        })
        const PresetPicker = mod.default

        const settings = makeBaseSettings()
        settings.runQueue.enableTraineeRotation = true
        settings.runQueue.traineeRotation = [
            { inGameName: "Zenno Rob Roy", presetKey: toCustomPresetKey(zennoPreset.id), customPresetName: zennoPreset.name, scenario: "Grandmasters" },
        ]

        const pressDelete = (hasPausedQueue: boolean) => {
            alertMock.mockClear()
            let tree!: ReturnType<typeof TestRenderer.create>
            act(() => {
                tree = TestRenderer.create(
                    React.createElement(
                        BotStateContext.Provider,
                        { value: { settings, setSettings: jest.fn() } },
                        React.createElement(PresetPicker as React.ComponentType<any>, {
                            visible: true,
                            onClose: jest.fn(),
                            onApply: jest.fn(),
                            hasPausedQueue,
                        })
                    )
                )
            })
            // Expand the custom preset row first so the Delete button renders.
            const rowToggle = tree.root.findAllByType(MockTouchableOpacity).find((b: any) => collectText(b).includes("Paused Ace"))
            expect(rowToggle).toBeDefined()
            act(() => {
                rowToggle!.props.onPress()
            })
            const deleteBtn = tree.root.findAllByType(MockTouchableOpacity).find((b: any) => collectText(b).trim() === "Delete")
            expect(deleteBtn).toBeDefined()
            act(() => {
                deleteBtn!.props.onPress()
            })
            expect(alertMock).toHaveBeenCalledTimes(1)
            return String(alertMock.mock.calls[0][1])
        }

        const pausedMsg = pressDelete(true)
        expect(pausedMsg).toContain("Your paused queue uses this preset and will not be able to continue if you delete it.")

        const idleMsg = pressDelete(false)
        expect(idleMsg).not.toContain("paused queue")
    })

    it("CustomPresetImportModal notes when Overwrite replaces the currently applied preset and uses colons instead of em-dashes", () => {
        const existing = makePreset({ id: "cp_applied", name: "Applied Build", traineeName: "Zenno Rob Roy" })
        const incomingJson = serializeCustomPresetExport({
            ...existing,
            overrides: {
                ...existing.overrides,
                training: { maximumFailureChance: 10 },
            },
        })
        const conflictPlan = parseAndValidateCustomPresetImport(incomingJson, [existing])
        expect(conflictPlan.ok).toBe(true)
        expect(conflictPlan.entries[0].conflict?.existing.id).toBe(existing.id)

        const mod = loadTsxModule("components/PresetPicker/CustomPresetImportModal.tsx", {
            "react-native": {
                Alert: { alert: jest.fn() },
                Modal: MockModal,
                ScrollView: MockScrollView,
                TouchableOpacity: MockTouchableOpacity,
                View: MockView,
            },
            "lucide-react-native": iconStub,
            "react-native-safe-area-context": { useSafeAreaInsets: () => ({ top: 0, bottom: 0, left: 0, right: 0 }) },
            "components/ui/text": { Text: MockText },
            "context/ThemeContext": makeThemeStub(),
            "lib/customPresets": customPresetsLib,
            "lib/customPresetsStore": { customPresetsStore: { getSnapshot: () => [existing], commitImportPlan: jest.fn() } },
            "lib/logger": { logErrorWithTimestamp: () => {} },
        })
        const CustomPresetImportModal = mod.default as React.ComponentType<any>

        let tree!: ReturnType<typeof TestRenderer.create>
        act(() => {
            tree = TestRenderer.create(
                React.createElement(CustomPresetImportModal, {
                    plan: conflictPlan,
                    fileName: "applied.json",
                    appliedCustomPresetId: existing.id,
                    onClose: jest.fn(),
                    onCommitted: jest.fn(),
                })
            )
        })

        // Before clicking Overwrite, modal already warns that Overwrite replaces current settings.
        expect(collectText(tree.root)).toContain("This preset is currently applied. Choosing Overwrite will also replace your current settings.")

        // After clicking Overwrite, the amber note confirms replacing currently applied settings.
        const overwriteBtn = tree.root.findAllByType(MockTouchableOpacity).find((b: any) => collectText(b).trim() === "Overwrite")
        expect(overwriteBtn).toBeDefined()
        act(() => {
            overwriteBtn!.props.onPress()
        })
        expect(collectText(tree.root)).toContain("Replaces your existing custom preset and your currently applied settings")

        // Invalid import error banner uses a colon, not an em-dash.
        const invalidPlan = parseAndValidateCustomPresetImport("{not-json", [])
        act(() => {
            tree.update(
                React.createElement(CustomPresetImportModal, {
                    plan: invalidPlan,
                    fileName: "broken.json",
                    appliedCustomPresetId: null,
                    onClose: jest.fn(),
                    onCommitted: jest.fn(),
                })
            )
        })
        const errText = collectText(tree.root)
        expect(errText).toContain("Cannot import this file:")
        expect(errText).not.toContain("—")
    })

    it("SaveCustomPresetModal preserves a disabled racingPlan when saving and formats validation errors with a colon", async () => {
        const BotStateContext = React.createContext<any>(null)
        const pickedPlan = JSON.stringify([
            {
                raceName: "Arima Kinen",
                date: "Classic Class December, Second Half",
                priority: 0,
                turnNumber: 48,
            },
        ])
        const settings = makeBaseSettings()
        settings.racing.enableRacingPlan = false
        settings.racing.racingPlan = pickedPlan

        let savedPreset: CustomPreset | null = null
        const mod = loadTsxModule("components/PresetPicker/SaveCustomPresetModal.tsx", {
            "react-native": {
                Alert: { alert: jest.fn() },
                Modal: MockModal,
                ScrollView: MockScrollView,
                TextInput: MockTextInput,
                TouchableOpacity: MockTouchableOpacity,
                View: MockView,
            },
            "lucide-react-native": iconStub,
            "react-native-safe-area-context": { useSafeAreaInsets: () => ({ top: 0, bottom: 0, left: 0, right: 0 }) },
            "components/ui/text": { Text: MockText },
            "context/BotStateContext": { BotStateContext },
            "context/ThemeContext": makeThemeStub(),
            "hooks/useKeyboardHeight": { useKeyboardHeight: () => 0 },
            "lib/customPresets": customPresetsLib,
            "lib/customPresetsStore": {
                customPresetsStore: {
                    save: async (preset: CustomPreset) => {
                        savedPreset = preset
                        return preset
                    },
                },
            },
            "lib/logger": { logErrorWithTimestamp: () => {} },
        })
        const SaveCustomPresetModal = mod.default as React.ComponentType<any>

        const onSaved = jest.fn()
        let tree!: ReturnType<typeof TestRenderer.create>
        act(() => {
            tree = TestRenderer.create(
                React.createElement(
                    BotStateContext.Provider,
                    { value: { settings, setSettings: jest.fn() } },
                    React.createElement(SaveCustomPresetModal, {
                        visible: true,
                        existingPresets: [],
                        onClose: jest.fn(),
                        onSaved,
                    })
                )
            )
        })

        // Enter a valid name and press Save Preset -> saved preset keeps the disabled racingPlan.
        const nameInput = tree.root.findAllByType(MockTextInput).find((i: any) => i.props.placeholder === "e.g. Mile Ace Build")
        expect(nameInput).toBeDefined()
        act(() => {
            nameInput!.props.onChangeText("Saved Disabled Plan")
        })
        const saveBtn = tree.root.findAllByType(MockTouchableOpacity).find((b: any) => collectText(b).trim() === "Save Preset")
        expect(saveBtn).toBeDefined()
        await act(async () => {
            saveBtn!.props.onPress()
            await Promise.resolve()
        })
        expect(onSaved).toHaveBeenCalledTimes(1)
        expect(savedPreset).not.toBeNull()
        expect(savedPreset!.overrides.racing?.enableRacingPlan).toBe(false)
        expect(savedPreset!.overrides.racing?.racingPlan).toBe(pickedPlan)

        // When validation fails (e.g., out-of-range failure chance), error header uses a colon, not an em-dash.
        const brokenSettings = makeBaseSettings()
        brokenSettings.training.maximumFailureChance = 999
        act(() => {
            tree.update(
                React.createElement(
                    BotStateContext.Provider,
                    { value: { settings: brokenSettings, setSettings: jest.fn() } },
                    React.createElement(SaveCustomPresetModal, {
                        visible: true,
                        existingPresets: [],
                        onClose: jest.fn(),
                        onSaved,
                    })
                )
            )
        })
        const text = collectText(tree.root)
        expect(text).toContain("Cannot save:")
        expect(text).not.toContain("—")
    })
})
