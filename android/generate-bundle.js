const childProcess = require("child_process")
const path = require("path")
const fs = require("fs")

// Get the project root directory (one level up from android/).
// This script is located in android/, so we need to go up to the React Native project root.
const projectRoot = path.resolve(__dirname, "..")
const assetsDir = path.resolve(__dirname, "app/src/main/assets")

function resolveReactNativeCliPath(rootDir = projectRoot) {
    return require.resolve("react-native/cli.js", { paths: [rootDir] })
}

function buildBundleArgs(targetAssetsDir = assetsDir) {
    return [
        "bundle",
        "--platform",
        "android",
        "--dev",
        "false",
        "--entry-file",
        "index.js",
        "--bundle-output",
        path.join(targetAssetsDir, "index.android.bundle"),
        "--assets-dest",
        path.join(targetAssetsDir, ".."),
    ]
}

function runBundle({ rootDir = projectRoot, targetAssetsDir = assetsDir, execFileSync = childProcess.execFileSync } = {}) {
    // Ensure the Android assets directory exists before attempting to generate the bundle.
    if (!fs.existsSync(targetAssetsDir)) {
        fs.mkdirSync(targetAssetsDir, { recursive: true })
    }

    console.log("Generating React Native bundle...")
    console.log("Project root:", rootDir)
    console.log("Assets directory:", targetAssetsDir)

    const cliPath = resolveReactNativeCliPath(rootDir)
    const bundleArgs = buildBundleArgs(targetAssetsDir)

    console.log("Running command:", process.execPath, cliPath, bundleArgs.join(" "))

    // Invoke the project's own react-native CLI directly via Node instead of npx,
    // avoiding npm/npx PATH resolution failures across Windows and Linux build environments.
    execFileSync(process.execPath, [cliPath, ...bundleArgs], {
        cwd: rootDir,
        stdio: "inherit",
    })

    console.log("Bundle generated successfully!")
}

module.exports = {
    resolveReactNativeCliPath,
    buildBundleArgs,
    runBundle,
}

if (require.main === module) {
    try {
        runBundle()
    } catch (error) {
        console.error("Failed to generate bundle:", error.message)
        process.exit(1)
    }
}
