# LSPosed contributor guide

## Project overview

LSPosed is a Riru/Zygisk module that implements an ART hooking framework compatible with the original Xposed API. It hooks apps without modifying their APKs, using LSPlant for ART hooks and Dobby for inline hooks. The repository builds the native zygote loader, injected framework DEX, privileged daemon, manager app, and Magisk installation ZIPs.

- Supported Android versions: 9 through 14 (API 28–34).
- Supported installation methods: Riru 25+ on Magisk 23+, or Zygisk on Magisk 24+.
- Primary implementation languages: Java, C++, C, AIDL, Android XML, shell, and Kotlin Gradle DSL. The manager depends on Kotlin libraries, but its own sources are Java.
- License: GPLv3; see `LICENSE` and `README.md`. Preserve the existing license headers when editing files.

## Toolchain and setup

The versions are pinned in the root `build.gradle.kts`, `gradle.properties`, and `gradle/wrapper/gradle-wrapper.properties`:

- Gradle 8.4 via `./gradlew`; Android Gradle Plugin 8.1.2.
- JDK 17 is used in CI. Android modules compile Java with source/target compatibility 17; `hiddenapi:stubs` explicitly uses Java 8 compatibility.
- Android SDK platform 34, build tools 34.0.0, NDK 26.0.10792818, and CMake 3.22.1 or newer.
- Native builds target `arm64-v8a` and `armeabi-v7a`, with C++20 and C18.
- `ANDROID_HOME`/`ANDROID_SDK_ROOT` or `local.properties` must point to an Android SDK. Do not commit `local.properties`.

All native dependencies under `external/` are vendored directly in this repository; there are no git submodules to initialize.

Version information comes from Git tags and `origin/master` history in the root Gradle script, with fallback version `1.0` and code `1`. Use a full clone with tags and the expected remote ref when version numbers matter.

## Build and package commands

Run commands from the repository root.

```sh
# Build a debug Magisk ZIP, including manager, daemon, framework, and native binaries
./gradlew zipRiruDebug
./gradlew zipZygiskDebug

# Build the corresponding release ZIPs
./gradlew zipRiruRelease
./gradlew zipZygiskRelease

# Build all flavor/build-type ZIP variants
./gradlew zipAll

# Smaller checks while working on an individual module
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
./gradlew :daemon:assembleDebug
./gradlew :hiddenapi:bridge:build
```

`zipRiruDebug` or `zipZygiskDebug` is the most useful full debug verification because packaging also builds `:app`, `:daemon`, `:core`, and `:dex2oat`. The CI release command is:

```sh
./gradlew --no-daemon --no-build-cache -PLSPOSED_NO_LOGCAT=true -PLSPOSED_SCOPE_HINT=true zipRiruRelease zipZygiskRelease
```

ZIPs are written to `magisk-loader/release/` as `LSPosed-v<version>-<versionCode>-<flavor>-<buildType>.zip`. Packaging expands shell/module templates, collects both APKs, `liblspd.so`, `lspd.dex`, and `dex2oat`, and generates a SHA-256 file for each packaged file. Daemon/framework and manager release builds use R8 minification and resource shrinking, and native release builds use thin LTO; debug symbols are separated under module build directories when configured.

Optional signing values are read from Gradle properties: `androidStoreFile`, `androidStorePassword`, `androidKeyAlias`, and `androidKeyPassword`. Keep credentials in an uncommitted local properties file or CI secrets. Without a configured release key, release APKs use the debug signing key. The daemon embeds the manager signing certificate in generated `SignInfo.java`, so rebuild the daemon whenever manager signing changes.

The root Gradle script and CI both use build tools 34.0.0; install that version locally to match Gradle.

## Device development tasks

These tasks require `adb`, a connected rooted device, and an existing LSPosed installation. They modify the device, not just the workspace.

```sh
./gradlew pushRiruDebug                 # push ZIP to /data/local/tmp
./gradlew flashRiruDebug                # install through magisk --install-module as root
./gradlew flashAndRebootRiruDebug       # install and reboot
./gradlew reRunDaemon                   # push debug daemon/APK native library and restart lspd
./gradlew reRunApp                      # replace manager.apk and restart the daemon
./gradlew openApp                       # open the parasitic manager through com.android.shell
```

Replace `RiruDebug` with `ZygiskDebug` or a release variant as needed. Flash/reboot tasks have immediate device-wide effects; do not run them as ordinary build verification. Runtime verification needs a supported rooted Android device: install the ZIP, reboot, open the manager, enable a known module and scope, then inspect manager logs/logcat and exercise the hooked app. A host-side compile cannot validate ART hooks, binder IPC, SELinux rules, or zygote injection.

## Module map and runtime flow

- `magisk-loader/`: Android application module with `Riru` and `Zygisk` product flavors. Its native `liblspd.so` is loaded into zygote processes. It obtains framework DEX and an obfuscation map over binder, loads the DEX with `InMemoryDexClassLoader`, initializes LSPlant/Dobby hooks, and calls `org.lsposed.lspd.core.Main.forkCommon`. `magisk-loader/magisk_module/` contains installation, boot, SELinux, and launcher scripts. `build.gradle.kts` also defines all ZIP and adb tasks.
- `core/`: Static native hooking bridge plus the injected Java framework. Java packages under `de.robv.android.xposed`, `android.content.res`, and `android.app` implement the Xposed-compatible API. `Startup` installs bootstrap hooks and loads modules; `nativebridge/` connects Java to JNI; `hooker/` contains process/application hooks; `deopt/` handles ART deoptimization.
- `daemon/`: Privileged `lspd` process launched through `app_process` by `magisk_module/daemon`. `ServiceManager` owns application, manager, system-server, package/configuration, logging, module, and dex2oat services. Its native library supports logging, obfuscation, and dex2oat integration. System notifications and notification-driven scope approval are removed; modern module scope requests are denied and scopes remain configurable through the manager.
- `app/`: Lightweight LSPosed manager UI (`org.lsposed.manager`), implemented as a single Activity with programmatic AndroidX/RecyclerView views. It manages modules/scopes, settings and backups; repository, community and notification pages/settings are removed. Logcat builds also have a Logs page. No-logcat builds show only Overview, Modules and Settings, with diagnostic export under Settings. The manager can run standalone or be injected parasitically into `com.android.shell` (UID 2000).
- `dex2oat/`: Small native dex2oat wrapper used on API 29+; unlike the other Android modules, its minimum SDK is 29.
- `hiddenapi/stubs/`: Compile-only Android/internal API signatures. These stubs let framework code compile against hidden APIs; they are not runtime implementations.
- `hiddenapi/bridge/`: Java helpers for accessing hidden APIs and in-memory DEX loading, compiled against the stubs.
- `services/manager-service/`: AIDL manager API (`ILSPManagerService`) and models shared by manager and daemon. It exposes `:services:xposed-service:interface` as an `api` dependency.
- `services/daemon-service/`: AIDL contracts between injected processes, system server, and daemon, plus shared utility code.
- `external/`: CMake aggregation and vendored libc++/libc++abi, LSPlant (with DexBuilder and parallel-hashmap), Dobby, and fmt header-only library. Native projects build with no Android STL, no RTTI, and no exceptions.

At runtime, Riru/Zygisk loads `liblspd.so` during process specialization. The native loader communicates with the daemon and injects `lspd.dex`; `core` initializes Xposed and module hooks in the target process. The daemon coordinates framework services and configuration, while the manager talks to it through `ILSPManagerService`. Changes spanning these boundaries often require coordinated edits in Java, AIDL, native code, ProGuard rules, and packaging scripts.

`LSPOSED_SCOPE_HINT=true` enables the early process filter. The target list is loaded at startup from `/data/riru/scope_hint.list` (one package name per line, `#` comments allowed); entries also match colon-suffixed subprocesses. The manager and injected host package names come from the Gradle build configuration. If the list file is absent, the filter is disabled and all processes pass; additional scopes selected in the manager must be listed in the file for the native pre-fork filter to let them through. The CI core workflow enables this filter and no-logcat by default.

## Source organization and generated files

Use normal Android source sets: `src/main/java`, `src/main/aidl`, `src/main/res`, and module-specific `src/main/jni` or `src/main/cpp`. This fork's manager has no telemetry source sets or shared `app/src/common/res` resources.

Several files are generated and should not be edited as source:

- `core/src/main/jni/src/config.cpp` is expanded from `core/src/main/jni/template/config.cpp` during Gradle configuration and is gitignored.
- `magisk-loader/src/main/jni/src/loader.cpp` is generated by CMake from `magisk-loader/src/main/jni/template/loader.cpp` in the build directory.
- `daemon/build/generated/source/signInfo/<variant>/org/lsposed/lspd/util/SignInfo.java` is generated from the manager signing certificate.
- BuildConfig and resource optimization generate manager outputs under `app/build/`; the manager does not use Safe Args, View Binding, or Material theme builder.

Edit templates or Gradle/CMake inputs rather than generated outputs. Avoid committing `build/`, `.cxx/`, `.gradle/`, or `magisk-loader/release/` artifacts.

## Vendored Java libraries and external Maven dependencies

Library Java sources are vendored into the repository instead of resolving the corresponding Maven AAR/JARs or building `libxposed` from external Git repositories in CI. Native libraries remain vendored under `external/` (`cxx`, `dobby`, `fmt`, `lsplant`) as before.

- `external/libxposed-api/` — `libxposed/api` Java sources from commit `a42f85d06eac3373d266a534ab3b31a584b30774` (Apache-2.0 `LICENSE`), added to `core`'s Java `sourceSets` and compiled into `lspd.dex` (package `io.github.libxposed.api` unchanged, kept by `core/proguard-rules.pro`).
- `services/daemon-service/src/main/aidl/io/github/libxposed/service/` — `IXposedService.aidl` and `IXposedScopeCallback.aidl` from `libxposed/service` commit `4351a735755c86c031a977a62e52005b23048c4d` (license in `services/daemon-service/licenses/libxposed-service-LICENSE.txt`), compiled by local AIDL and implemented by daemon services with unchanged binder transaction codes.
- `external/commons-lang3/` — Apache Commons Lang 3.13.0 source subset covering `ClassUtils`, package-private `MemberUtils` (used by local `MemberUtilsX`), and `SerializationUtils`, computed from `javac` implicit compilation of those entry points and verbatim from `commons-lang3-3.13.0-sources.jar` (`LICENSE.txt` and `NOTICE.txt` in `external/commons-lang3/`). Shared via `java.srcDir` in both `core` and `daemon`.
- `external/axml/` — `axml` 2.1.3 Java sources (`pxb.android.*`, Apache-2.0 `LICENSE` from `Sable/axml`) compiled into `core` via `java.srcDir`. The 2013 `slf4j-api` dependency is removed: `ArscParser`'s trace logger is a no-op `D()` without trace loops and `AxmlReader`'s unsupported-tag warning uses `android.util.Log`.
- `services/manager-service/src/main/{java,aidl}/rikka/parcelablelist/` — `parcelablelist` 2.0.1 `BaseParcelableListSlice`, `ParcelableListSlice`, `StringListSlice` sources and their two `.aidl` declarations from `RikkaApps/RikkaX` (MIT license in `services/manager-service/licenses/`), package `rikka.parcelablelist` unchanged.
- `app/src/main/java/org/lsposed/hiddenapibypass/` — `AndroidHiddenApiBypass` 4.3 `HiddenApiBypass.java` and `Helper.java` (`LICENSE.txt` in the same package directory; `BuildConfig.DEBUG` mapped to `org.lsposed.manager.BuildConfig`, and the three `VMRuntime` compile-time references replaced by `Class.forName("dalvik.system.VMRuntime")` so AGP's `--system` `jdkImage` package split does not hide the class from javac), with the upstream AAR consumer ProGuard rules moved into `app/proguard-rules.pro`, plus an explicit `-keep class org.lsposed.manager.App { *; }` so R8 cannot shrink `Application.onCreate` (and the `instance` singleton) when bare `proguardFiles` omits default application rules and `compileOnly(projects.hiddenapi.stubs)` for the hidden `VMRuntime`/`sun.misc.Unsafe` classes (the compile-only `Unsafe` stub in `hiddenapi/stubs` is never packaged into APKs).

Remaining Maven library dependencies (all from Google `google()` repositories and actively maintained by Google) are `androidx.core:core:1.12.0`, `androidx.recyclerview:recyclerview:1.3.1`, `com.android.tools.build:apksig:8.1.2`, and `compileOnly` `androidx.annotation:annotation` (`core`/`daemon`/`manager-service` use `compileOnly` 1.7.0; `app` uses `androidx.core`'s transitive 1.6.0 compile classpath due to its `strictly 1.6.0` constraint). `settings.gradle.kts` has no `mavenLocal()` or Sonatype repository. Build-time Gradle plugins (`org.lsposed.lsplugin` cmaker/resopt/apksign/jgit from `LSPosed/LSPlugin`, and AGP 8.1.2) are still resolved from plugin repositories and are build tooling rather than packaged runtime libraries. Keep `gradle/libs.versions.toml` entries pruned to only what module/root build scripts reference.

## Coding conventions and cross-cutting changes

- Match the surrounding Java/C++ style: four-space indentation, existing brace placement, imports, naming, and logging idioms. Java code commonly uses `var` where supported. There is no repository-wide Spotless, ktlint, Checkstyle, or clang-format configuration.
- Use LF line endings except for the existing Windows `.bat`/`.cmd` rules in `.gitattributes`.
- Native code uses hidden visibility and disables exceptions/RTTI. Preserve the existing warning and optimization flags; do not casually switch to the platform STL because `external/CMakeLists.txt` supplies the bundled C++ runtime.
- Android internal APIs must remain compatible across API 28–34. Add only the required declarations to `hiddenapi/stubs`, and guard version-specific behavior with SDK checks. Stubs should stay `compileOnly` dependencies rather than being packaged at runtime.
- AIDL interfaces and parcelable models cross process and module boundaries. Update every producer/consumer, preserve binder transaction compatibility where required, and verify both daemon and manager builds after changes.
- R8 aggressively repackages daemon/framework/manager release code. Update module `proguard-rules.pro` files for JNI methods, reflection entry points, and native-loaded class/method names. Existing keep rules for Xposed APIs, `Main`/`forkCommon`, `BridgeService`, and `Constants.setBinder` are runtime requirements.
- Manager/daemon authentication depends on matching signing certificates and package/UID checks. Do not weaken signature verification, binder caller checks, SELinux contexts, file permissions, or installation checks for convenience.
- Magisk scripts contain `@FLAVOR@`, `@DEBUG@`, Riru, and module metadata placeholders. Preserve token names and shell quoting, and test both installation flavors when changing packaging or boot scripts.
- Update English string sources in `app/src/main/res/values/strings.xml` and `daemon/src/main/res/values/strings.xml`. Only English and Chinese (`values-zh-rCN`, `values-zh-rHK`, `values-zh-rTW`) resources are kept. Crowdin configuration tracks these files; follow the existing localization workflow rather than inventing separate translation files or mechanisms.

## Testing and CI

There are currently no `src/test` or `src/androidTest` test trees and no project-specific test runner. Do not treat a successful Gradle build as runtime proof of hooking behavior.

For a focused change, compile the affected module and run manager lint when relevant. For framework, native, daemon, AIDL, or packaging changes, build at least one complete debug ZIP; build both Riru and Zygisk variants when shared loader or packaging code changes. Exercise runtime changes on a real supported rooted device, including manager startup, daemon restart, module activation/scope, and logs.

### Hook bridge and `staticScope` regression checks

CI build and artifact check:

```sh
gh workflow run core.yml -R <owner>/LSPosed --ref main -f no_logcat=true -f scope_hint=true
gh run watch <run-id> -R <owner>/LSPosed
gh run download <run-id> -R <owner>/LSPosed -n lsposed-riru-release -D <out-dir>
(cd <out-dir> && sha256sum -c SHA256SUMS)
```

Pass criteria: workflow conclusion is `success` and `sha256sum -c` reports OK. The packaged `daemon` script must contain `mkdir -p /data/resource-cache` and must not mount tmpfs itself before daemon namespace isolation; `sh -n` checks on `daemon`, `post-fs-data.sh`, and `service.sh` must pass. At runtime on a rooted test environment, `lspd`'s `/proc/<pid>/ns/mnt` inode must differ from PID 1's, `/proc/<pid>/mountinfo` must show slave propagation (`master:<peer-id>`) on the `/` mount entry and a `tmpfs` mount at `/data/resource-cache`, and that `tmpfs` mount must not be mounted in PID 1's mount namespace.

After installing the CI Riru ZIP on a supported test environment, enable a test module and verify:

1. Legacy hook/unhook loop: hook a frequently called method for 100 cycles (invoke between cycles), then unhook and invoke once more. Expected: callbacks fire exact expected counts inside hook windows, original results are returned after unhook, and logcat has no JNI `GlobalReferenceTable` overflow or native crash.
2. Modern libxposed API 100 hook/unhook: register two hooker classes on the same method, invoke, unhook one via its `MethodUnhooker`, invoke again, then unhook the second twice. Expected: only still-registered hooks fire after each unhook, repeated unhook is idempotent, and counts match exact expected values.
3. Origin invocation without hooks: from a libxposed module context, call `newInstanceOrigin` on a constructor that was never hooked and `invokeSpecial` on a super method returning primitive and reference types. Expected: initialized instance fields and return values match normal construction/super calls, thrown exceptions propagate to the caller, and wrong argument counts throw `IllegalArgumentException` without crashing the target process.
4. `staticScope` enforcement: package a modern module with `staticScope=true`, `scope.list` containing only `pkgA` (no `system`), and seed DB scope for both `pkgA` and `pkgB` (or restore a backup containing extra scopes). Expected: in the manager module detail page `pkgB`'s scope checkbox is disabled and unchecked, `pkgA` remains toggleable, and runtime logs show the module loaded in `pkgA` and never in `pkgB` or `system_server`. Confirm the packaged `daemon` script starts cleanly with `sh -n` and that `lspd` starts with its own private mount namespace (`/proc/<lspd-pid>/ns/mnt` differs from PID 1).

### Vendored Java dependency self-containment checks

Static audit (must print nothing):

```sh
grep -rn -E "libs\.libxposed|libs\.commons|libs\.axml|libs\.hiddenapibypass|rikkax|mavenLocal|libxposed-cache|org\.slf4j" \
  build.gradle.kts settings.gradle.kts gradle/libs.versions.toml \
  core/build.gradle.kts daemon/build.gradle.kts app/build.gradle.kts services/manager-service/build.gradle.kts \
  .github/workflows/ external/axml/src
```

CI and artifact verification (on a cold runner cache, proving no mavenLocal libxposed is needed):

```sh
gh workflow run core.yml -R <owner>/LSPosed --ref main -f no_logcat=true -f scope_hint=true
gh run watch <run-id> -R <owner>/LSPosed
gh run download <run-id> -R <owner>/LSPosed -n lsposed-riru-release -D <out-dir>
(cd <out-dir> && sha256sum -c SHA256SUMS)
unzip -p <out-dir>/LSPosed-riru-release.zip framework/lspd.dex > <out-dir>/lspd.dex
strings <out-dir>/lspd.dex | grep -F "Lio/github/libxposed/api/XposedInterface;"
! strings <out-dir>/lspd.dex | grep -q "org/slf4j"
```

Pass criteria: workflow succeeds on a fresh runner without `libxposed` checkout/cache steps, `SHA256SUMS` matches, `lspd.dex` contains the kept `XposedInterface` API class descriptor, and no `org/slf4j` references remain in `lspd.dex`.

Runtime smoke on a rooted test environment (or Lepton Riru container): install the ZIP and `manager.apk`, enable a modern module and a legacy module for a target package, then verify in the manager that Overview reports activated, Modules lists the installed modules with their names and min API metadata (exercises vendored `axml` `AxmlReader` parsing manifests and `ParcelableListSlice` list parceling over Binder), opening a module's detail page and toggling a scope persists after leaving and re-entering (exercises daemon DB config serialization/deserialization), and logcat shows module hooks loading with no `ClassNotFoundException`/`NoClassDefFoundError` for `org/slf4j`, `org/apache/commons/lang3`, `rikka/parcelablelist`, `io/github/libxposed`, or `org/lsposed/hiddenapibypass`.

### Manager UI smoke test

The manager is a single-activity UI with programmatic views; it must work both as
an installed app and through the parasitic shell launch path. After `:app:assembleRelease`
(or a CI manager artifact):

1. Install the APK, open the manager, and check the overview shows the active
   framework version, API level, SELinux and system_server status.
2. Open Modules, enable a test module, open its detail page, search for an app,
   toggle it in the scope list, then leave and re-enter the page; the selection
   must persist.
3. For a logcat build, open Logs, switch between module and verbose tabs,
   refresh, and save the log archive through the document picker. For a no-logcat
   build, confirm there is no Logs page or verbose toggle and export diagnostics
   from Settings.
4. Open Settings and verify backup/restore completes without crashing. Confirm
   there are no notification controls, status notifications or module-update
   notifications. A modern module's runtime scope request must be denied while
   manually configured scopes continue to work.
5. For a module with no saved scope, enable it from the module list. The manager
   must open its detail page without marking it enabled; enabling it there must
   save the recommended or selected scope. With scopes configured for multiple
   Android users, edit one user's scope and verify every other user's scope is
   preserved.
6. On API 28, cold-start the parasitic manager twice. The first start must create
   `cache/lsposed-<versionCode>-<sha256>.apk` with the same hash as the daemon manager
   APK; the second start must reuse that file without changing its timestamp. Replace
   the manager with a different build using the same versionCode and verify that a new
   cache is selected. Repeated upgrades must leave only the current cache.
7. Confirm the manager reports the version of the artifact you installed. A
   manager-only update may legitimately have a different version from the
   daemon; matching signing certificates and AIDL are what matter. Verify that a
   stale manager APK is replaced through the module/stage2 deployment path, not
   only by reinstalling the manager package.
8. On API 33/34, open the manager and install, uninstall, and update a module.
   The manager must not crash during receiver registration and must refresh after
   each daemon notification.
9. In a logcat build, load a log near the daemon's 4 MiB cap. The UI must retain only the last 2000
   lines and remain scrollable; saving must still export the complete log. Keep a
   scope for an uninstalled package, edit another scope, reinstall that package,
   and verify its original selection remains.

`.github/workflows/core.yml` and `.github/workflows/app.yml` run only through manual dispatch. They check out full history, use JDK 17 and Ubuntu 22.04, and upload their artifacts with `SHA256SUMS`; the core workflow builds both `zipRiruRelease` and `zipZygiskRelease`, then publishes the Riru artifact. Both workflows share a concurrency group so their updates to the `latest` release are serialized. Release signing is optional in CI and falls back to the debug key when secrets are absent. `.github/workflows/crowdin.yml` uploads changed English string sources to Crowdin.
