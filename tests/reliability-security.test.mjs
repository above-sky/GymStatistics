import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";

const read = (path) => fs.readFileSync(new URL(`../${path}`, import.meta.url), "utf8");
const exists = (path) => fs.existsSync(new URL(`../${path}`, import.meta.url));

test("manifest enforces HTTPS via network_security_config and excludes KeyStore prefs from backup", () => {
  const manifest = read("app/src/main/AndroidManifest.xml");
  assert.doesNotMatch(manifest, /usesCleartextTraffic="true"/);
  assert.match(manifest, /android:networkSecurityConfig="@xml\/network_security_config"/);
  assert.match(manifest, /android:dataExtractionRules="@xml\/data_extraction_rules"/);
  assert.match(manifest, /android:fullBackupContent="@xml\/backup_rules"/);
  assert.match(manifest, /WorkoutForegroundService/);
  assert.match(manifest, /FOREGROUND_SERVICE_SPECIAL_USE/);

  assert.equal(exists("app/src/main/res/xml/network_security_config.xml"), true);
  assert.match(read("app/src/main/res/xml/network_security_config.xml"), /cleartextTrafficPermitted="false"/);
  assert.match(read("app/src/main/res/xml/data_extraction_rules.xml"), /ai_settings\.xml/);
  assert.match(read("app/src/main/res/xml/backup_rules.xml"), /ai_settings\.xml/);
});

test("repositories use atomic writes and corrupt-file backups", () => {
  const workoutRepo = read("app/src/main/java/com/gymstatistics/data/WorkoutRepository.kt");
  const foodRepo = read("app/src/main/java/com/gymstatistics/data/FoodAnalysisRepository.kt");
  assert.match(workoutRepo, /backupCorruptFile\(/);
  assert.match(workoutRepo, /loadWithReport\(\)/);
  assert.match(foodRepo, /AtomicFile\(file\)/);
  assert.match(foodRepo, /Mutex\(\)/);
  assert.match(foodRepo, /backupCorruptFile\(/);
});

test("ViewModel awaits initialLoad before consuming writes and updates sync state on main thread", () => {
  const vm = read("app/src/main/java/com/gymstatistics/GymViewModel.kt");
  assert.match(vm, /initialLoad\.join\(\)/);
  assert.match(vm, /val started = withContext\(Dispatchers\.IO\)/);
  assert.match(vm, /syncToken = started\.authToken/);
});

test("LanSyncServer enforces token auth, size limit, and omits wildcard CORS", () => {
  const server = read("app/src/main/java/com/gymstatistics/server/LanSyncServer.kt");
  assert.doesNotMatch(server, /Access-Control-Allow-Origin/);
  assert.match(server, /HttpOnly; SameSite=Strict/);
  assert.match(server, /MAX_IMPORT_BODY_BYTES/);
  assert.match(server, /MessageDigest\.isEqual/);
});

test("in-app update checker uses HTTPS-only GitHub Releases API and manual trigger in settings", () => {
  assert.equal(exists("app/src/main/java/com/gymstatistics/data/AppUpdateChecker.kt"), true);
  const checker = read("app/src/main/java/com/gymstatistics/data/AppUpdateChecker.kt");
  const settings = read("app/src/main/java/com/gymstatistics/ui/SettingsSyncScreen.kt");
  assert.match(checker, /https:\/\/api\.github\.com\/repos\/above-sky\/GymStatistics\/releases\/latest/);
  assert.match(checker, /fun sanitizeHttpsUrl\(/);
  assert.match(checker, /fun compareVersions\(/);
  assert.match(checker, /suspend fun checkLatestRelease\(/);
  assert.match(settings, /Text\("应用与更新"/);
  assert.match(settings, /Text\("检查更新"/);
  assert.match(settings, /checkLatestRelease\(/);
});
