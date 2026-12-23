#!/usr/bin/env bash
set -euo pipefail

# Usage: bash scripts/build-rime.sh WORK_DIR CMAKE_3_25_OR_NEWER ANDROID_SDK [JOBS]
work=$(realpath "$1")
cmake=$(realpath "$2")
sdk=$(realpath "$3")
jobs=${4:-4}
ninja="$sdk/cmake/3.22.1/bin/ninja"
ndk="$sdk/ndk/28.2.13676358"
rime="$work/librime"
boost="$work/boost_1_88_0"
mkdir -p "$work"
if [[ ! -d "$rime/.git" ]]; then
    git clone --depth 1 --branch 1.19.0 https://github.com/rime/librime.git "$rime"
fi
if [[ $(git -C "$rime" rev-parse HEAD) != 49c36d6d1b637962900ac0be4e9fc78b5c09ef33 ]]; then
    echo "Expected librime 1.19.0 at 49c36d6d1b637962900ac0be4e9fc78b5c09ef33" >&2
    exit 1
fi
git -C "$rime" submodule update --init --jobs "$jobs" -- deps/leveldb deps/marisa-trie deps/opencc deps/yaml-cpp
if [[ ! -f "$boost/boost/version.hpp" ]]; then
    curl -fL https://archives.boost.io/release/1.88.0/source/boost_1_88_0.tar.bz2 -o "$work/boost.tar.bz2"
    tar -xjf "$work/boost.tar.bz2" -C "$work"
fi

build() {
    local source=$1 name=$2 target=$3
    shift 3
    "$cmake" -S "$source" -B "$work/$platform/$name" -G Ninja \
        -DCMAKE_MAKE_PROGRAM="$ninja" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DCMAKE_INSTALL_PREFIX="$prefix" -DCMAKE_PREFIX_PATH="$prefix" \
        -DBUILD_SHARED_LIBS=OFF "${toolchain[@]}" "$@"
    "$cmake" --build "$work/$platform/$name" --parallel "$jobs" --target "$target"
}

platform=${CIALLO_RIME_PLATFORM:-android}
prefix="$work/$platform/install"
toolchain=()
if [[ "$platform" == android ]]; then
    toolchain=(-DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake"
        -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static)
fi

build "$rime/deps/leveldb" leveldb install -DLEVELDB_BUILD_TESTS=OFF -DLEVELDB_BUILD_BENCHMARKS=OFF
build "$rime/deps/marisa-trie" marisa install -DBUILD_TESTING=OFF -DENABLE_TOOLS=OFF
build "$rime/deps/yaml-cpp" yaml install -DYAML_CPP_BUILD_TESTS=OFF -DYAML_CPP_BUILD_TOOLS=OFF
opencc="$rime/deps/opencc"
if [[ "$platform" == android ]]; then
    build "$opencc" opencc libopencc -DUSE_SYSTEM_MARISA=ON -DLIBMARISA="$prefix/lib/libmarisa.a" -DCMAKE_CXX_FLAGS="-I$prefix/include"
    mkdir -p "$prefix/include/opencc"
    cp "$opencc"/src/*.h "$opencc"/src/*.hpp "$work/$platform/opencc/src/Opencc_Export.h" "$prefix/include/opencc/"
    cp "$work/$platform/opencc/src/libopencc.a" "$prefix/lib/"
else
    build "$opencc" opencc install
fi
build "$rime" rime rime-static -DBUILD_STATIC=ON -DBUILD_TEST=OFF -DENABLE_LOGGING=OFF \
    -DBoost_INCLUDE_DIR="$boost" \
    -DLevelDb_INCLUDE_PATH="$prefix/include" -DLevelDb_LIBRARY="$prefix/lib/libleveldb.a" \
    -DMarisa_INCLUDE_PATH="$prefix/include" -DMarisa_LIBRARY="$prefix/lib/libmarisa.a" \
    -DOpencc_INCLUDE_PATH="$prefix/include" -DOpencc_LIBRARY="$prefix/lib/libopencc.a" \
    -DYamlCpp_INCLUDE_PATH="$prefix/include" -DYamlCpp_NEW_API="$prefix/include" \
    -DYamlCpp_LIBRARY="$prefix/lib/libyaml-cpp.a"

if [[ "$platform" == android ]]; then
    output=app/src/main/jniLibs/arm64-v8a
    mkdir -p "$output"
    compiler="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
    "$compiler/aarch64-linux-android26-clang++" -std=c++17 -O2 -shared -fPIC -static-libstdc++ \
        -Wl,--no-undefined,-z,max-page-size=16384,--exclude-libs,ALL \
        -I"$rime/src" app/src/main/cpp/rime_bridge.cpp \
        "$work/$platform/rime/lib/librime.a" "$prefix/lib/libopencc.a" \
        "$prefix/lib/libmarisa.a" "$prefix/lib/libleveldb.a" "$prefix/lib/libyaml-cpp.a" \
        -ldl -o "$output/libciallo_rime.so"
    "$compiler/llvm-strip" --strip-unneeded "$output/libciallo_rime.so"
fi
