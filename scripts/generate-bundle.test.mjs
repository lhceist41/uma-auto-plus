import assert from "node:assert/strict"
import fs from "node:fs"
import { createRequire } from "node:module"
import path from "node:path"
import test from "node:test"
import { fileURLToPath } from "node:url"

const require = createRequire(import.meta.url)
const repoRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")
const scriptPath = path.join(repoRoot, "android", "generate-bundle.js")
const { resolveReactNativeCliPath, buildBundleArgs } = require(scriptPath)

test("generate-bundle resolves the project's local react-native CLI without npx", () => {
    const cliPath = resolveReactNativeCliPath(repoRoot)
    const expected = path.join(repoRoot, "node_modules", "react-native", "cli.js")
    assert.equal(path.resolve(cliPath), path.resolve(expected))
    assert.ok(fs.existsSync(cliPath), "resolved react-native/cli.js must exist")

    const src = fs.readFileSync(scriptPath, "utf8")
    assert.ok(!src.includes("npx react-native"), "generate-bundle.js must not invoke npx react-native")
    assert.ok(src.includes("execFileSync(process.execPath"), "generate-bundle.js must invoke the local CLI directly via Node")
})

test("generate-bundle keeps the exact React Native bundle CLI arguments unchanged", () => {
    const assetsDir = path.join(repoRoot, "android", "app", "src", "main", "assets")
    assert.deepEqual(buildBundleArgs(assetsDir), [
        "bundle",
        "--platform",
        "android",
        "--dev",
        "false",
        "--entry-file",
        "index.js",
        "--bundle-output",
        path.join(assetsDir, "index.android.bundle"),
        "--assets-dest",
        path.join(assetsDir, ".."),
    ])
})
