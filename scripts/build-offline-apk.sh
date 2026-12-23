#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 3 ]]; then
    echo "Usage: bash scripts/build-offline-apk.sh BUILD_DIR GRADLE_MODULE_CACHE ANDROID_SDK" >&2
    exit 2
fi
work=$1
cache=$2
sdk=$3
bt=$sdk/build-tools/36.0.0
platform=$sdk/platforms/android-36/android.jar
src=app/src/main
find_artifact() {
    local group=$1 module=$2 version=$3 extension=${4:-jar}
    find "$cache/$group/$module/$version" -name "*.$extension" -print -quit
}
mkdir -p "$work"/{lib,gen,r,classes,test,dex}
awk '/<manifest/ { sub(/<manifest /, "<manifest package=\"com.ciallo.ime\" ") } { print }' "$src/AndroidManifest.xml" > "$work/AndroidManifest.xml"
"$bt/aapt2" compile --dir "$src/res" -o "$work/resources.zip"
"$bt/aapt2" link -I "$platform" --manifest "$work/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 36 --version-code 3 --version-name 1.1.0 --java "$work/gen" -A "$src/assets" -o "$work/resources.apk" "$work/resources.zip"
javac --release 17 -d "$work/r" "$work/gen/com/ciallo/ime/R.java"
app_libs=()
for module in datastore-core-android datastore-preferences-core-android datastore-android datastore-preferences-android; do
    aar=$(find_artifact androidx.datastore "$module" 1.1.7 aar)
    unzip -p "$aar" classes.jar > "$work/lib/$module.jar"
    app_libs+=("$work/lib/$module.jar")
done
for module in datastore-preferences-external-protobuf datastore-preferences-proto datastore-core-okio-jvm; do
    app_libs+=("$(find_artifact androidx.datastore "$module" 1.1.7)")
done
app_libs+=(
    "$(find_artifact org.jetbrains.kotlinx kotlinx-coroutines-core-jvm 1.7.3)"
    "$(find_artifact org.jetbrains.kotlinx kotlinx-coroutines-android 1.7.3)"
    "$(find_artifact com.squareup.okio okio-jvm 3.4.0)"
    "$(find_artifact org.jetbrains.kotlin kotlin-stdlib 2.2.10)"
    "$(find_artifact androidx.annotation annotation-jvm 1.7.0)"
    "$(find_artifact org.jetbrains annotations 23.0.0)"
)
IFS=:; classpath="${app_libs[*]}"; unset IFS
compiler="$(find_artifact org.jetbrains.kotlin kotlin-compiler-embeddable 2.2.10):$classpath"
reflect=$(find_artifact org.jetbrains.kotlin kotlin-reflect 1.6.10)
compiler="$compiler:$reflect"
mapfile -t sources < <(find "$src/java" -name '*.kt')
kotlinc() {
    java -Xmx1g -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 "$@"
}
kotlinc -classpath "$platform:$work/r:$classpath" -d "$work/classes" "${sources[@]}"
jar cf "$work/app.jar" -C "$work/classes" . -C "$work/r" .
junit="$(find_artifact junit junit 4.13.2):$(find_artifact org.hamcrest hamcrest-core 1.3)"
mapfile -t tests < <(find app/src/test -name '*.kt')
kotlinc -Xfriend-paths="$work/app.jar" -classpath "$platform:$work/app.jar:$classpath:$junit" -d "$work/test" "${tests[@]}"
java -cp "$work/test:$work/app.jar:$classpath:$junit:$platform" org.junit.runner.JUnitCore com.ciallo.ime.PlacementControllerTest com.ciallo.ime.PinyinEngineTest com.ciallo.ime.Utf8CandidateTest
"$bt/d8" --release --min-api 26 --lib "$platform" --output "$work/dex" "$work/app.jar" "${app_libs[@]}"
python3 - "$work" "$(find_artifact androidx.datastore datastore-core-android 1.1.7 aar)" "${app_libs[@]}" <<'PY'
import pathlib, shutil, sys, zipfile
work = pathlib.Path(sys.argv[1])
shutil.copyfile(work / 'resources.apk', work / 'unaligned.apk')
with zipfile.ZipFile(work / 'unaligned.apk', 'a') as apk:
    for dex in (work / 'dex').glob('classes*.dex'):
        apk.write(dex, dex.name, zipfile.ZIP_DEFLATED)
    with zipfile.ZipFile(sys.argv[2]) as aar:
        for name in aar.namelist():
            if name.startswith('jni/') and name.endswith('.so'):
                apk.writestr(name.replace('jni/', 'lib/', 1), aar.read(name))
    for library in pathlib.Path("app/src/main/jniLibs").glob("*/*.so"):
        apk.write(library, f"lib/{library.parent.name}/{library.name}")
    for dependency in sys.argv[3:]:
        with zipfile.ZipFile(dependency) as jar:
            for name in jar.namelist():
                if (name.endswith(('.kotlin_builtins', '.version')) or name.startswith('META-INF/services/')) and name not in apk.NameToInfo:
                    apk.writestr(name, jar.read(name), zipfile.ZIP_DEFLATED)
PY
"$bt/zipalign" -f -P 16 4 "$work/unaligned.apk" "$work/aligned.apk"
printf 'Unsigned release APK: %s\n' "$work/aligned.apk"
