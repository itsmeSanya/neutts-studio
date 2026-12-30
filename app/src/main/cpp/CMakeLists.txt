cmake_minimum_required(VERSION 3.22)
project(neutts_speaker LANGUAGES C CXX)

find_package(neutts REQUIRED CONFIG)
add_library(speaker SHARED speaker.cpp)
target_compile_features(speaker PRIVATE cxx_std_17)
target_link_libraries(speaker PRIVATE neutts::neutts)

# Tiny Voca Hindi is an independent ggml runtime; GGUF alone does not mean
# that its weights can be loaded by the NeuTTS engine.
include(FetchContent)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
FetchContent_Declare(ggml
    GIT_REPOSITORY https://github.com/ggml-org/ggml.git
    GIT_TAG v0.29.0
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(ggml)

# Fetch a pinned source revision only; model weights remain separate user files.
set(_tiny_voca_lfs_smudge "$ENV{GIT_LFS_SKIP_SMUDGE}")
set(ENV{GIT_LFS_SKIP_SMUDGE} "1")
FetchContent_Declare(tinyvoca_hindi_source
    GIT_REPOSITORY https://huggingface.co/RL10x/tiny-voca-hindi-5m
    GIT_TAG e437154f411a62df5fdeb5e828d1003944ebba96
)
FetchContent_GetProperties(tinyvoca_hindi_source)
if(NOT tinyvoca_hindi_source_POPULATED)
    FetchContent_Populate(tinyvoca_hindi_source)
endif()
set(ENV{GIT_LFS_SKIP_SMUDGE} "${_tiny_voca_lfs_smudge}")

find_package(Threads REQUIRED)
set(TINY_VOCA_HINDI_CPP "${tinyvoca_hindi_source_SOURCE_DIR}/cpp/src")
add_library(tinyvoca_hindi_engine STATIC
    "${TINY_VOCA_HINDI_CPP}/tts.cpp"
    "${TINY_VOCA_HINDI_CPP}/synth.cpp"
    "${TINY_VOCA_HINDI_CPP}/g2p.cpp"
)
target_include_directories(tinyvoca_hindi_engine PUBLIC "${TINY_VOCA_HINDI_CPP}")
target_compile_features(tinyvoca_hindi_engine PUBLIC cxx_std_17)
target_compile_options(tinyvoca_hindi_engine PRIVATE -O3 -fexceptions -frtti -fvisibility=hidden)
target_link_libraries(tinyvoca_hindi_engine PUBLIC ggml Threads::Threads)

add_library(tinyvoca_hindi SHARED tiny_voca_hindi_jni.cpp)
target_compile_features(tinyvoca_hindi PRIVATE cxx_std_17)
target_compile_options(tinyvoca_hindi PRIVATE -O2 -fexceptions -frtti)
target_link_options(tinyvoca_hindi PRIVATE -Wl,--exclude-libs,ALL)
target_link_libraries(tinyvoca_hindi PRIVATE tinyvoca_hindi_engine)
