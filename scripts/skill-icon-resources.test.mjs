import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import test from 'node:test';

const REPO_ROOT = path.resolve(import.meta.dirname, '..');
const SRC_ICONS_DIR = path.join(REPO_ROOT, 'src', 'pages', 'SkillSettings', 'icons');
const ANDROID_DRAWABLE_DIR = path.join(REPO_ROOT, 'android', 'app', 'src', 'main', 'res', 'drawable-mdpi');
const ANDROID_KEEP_XML = path.join(REPO_ROOT, 'android', 'app', 'src', 'main', 'res', 'raw', 'keep.xml');

test('every SkillSettings icon has a byte-identical Android drawable and keep.xml entry', () => {
    const srcIcons = fs
        .readdirSync(SRC_ICONS_DIR)
        .filter((name) => name.endsWith('.png'))
        .sort();
    assert.ok(srcIcons.length > 0, 'expected skill icons under src/pages/SkillSettings/icons');

    const keepXml = fs.readFileSync(ANDROID_KEEP_XML, 'utf8');
    const keepMatch = keepXml.match(/tools:keep="([^"]+)"/);
    assert.ok(keepMatch, 'keep.xml must declare a tools:keep attribute');
    const keptSet = new Set(keepMatch[1].split(','));

    const missingDrawables = [];
    const mismatchedDrawables = [];
    const missingKeepEntries = [];

    for (const filename of srcIcons) {
        const stem = path.basename(filename, '.png').toLowerCase();
        const resName = `src_pages_skillsettings_icons_${stem}`;
        const drawablePath = path.join(ANDROID_DRAWABLE_DIR, `${resName}.png`);
        if (!fs.existsSync(drawablePath)) {
            missingDrawables.push(resName);
        } else {
            const srcBuf = fs.readFileSync(path.join(SRC_ICONS_DIR, filename));
            const resBuf = fs.readFileSync(drawablePath);
            if (!srcBuf.equals(resBuf)) {
                mismatchedDrawables.push(resName);
            }
        }
        if (!keptSet.has(`@drawable/${resName}`)) {
            missingKeepEntries.push(resName);
        }
    }

    assert.deepEqual(missingDrawables, [], 'missing Android drawable-mdpi copies for SkillSettings icons');
    assert.deepEqual(mismatchedDrawables, [], 'Android drawable-mdpi copies differ from src/pages/SkillSettings/icons');
    assert.deepEqual(missingKeepEntries, [], 'missing tools:keep entries in android/app/src/main/res/raw/keep.xml');
});
