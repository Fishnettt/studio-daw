cmake_minimum_required(VERSION 3.22.1)

project(studioaudio LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Oboe is pulled straight from source at a pinned release: one audio API layer
# covers AAudio (API 27+) and OpenSL ES (API 26) without shipping prebuilt .so
# files we would have to audit for ABI/page-size alignment separately.
include(FetchContent)
FetchContent_Declare(
    oboe
    GIT_REPOSITORY https://github.com/google/oboe.git
    GIT_TAG 1.9.3
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(oboe)

add_library(studioaudio SHARED
    native-lib.cpp
    AudioEngine.cpp
    WavWriter.cpp
    WavReader.cpp
)

target_link_libraries(studioaudio PRIVATE oboe log)
