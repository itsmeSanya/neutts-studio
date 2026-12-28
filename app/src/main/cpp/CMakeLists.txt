cmake_minimum_required(VERSION 3.22)

project(neutts_speaker LANGUAGES CXX)

find_package(neutts REQUIRED CONFIG)

add_library(
    speaker
    SHARED
    speaker.cpp
)

target_compile_features(speaker PRIVATE cxx_std_17)

target_link_libraries(
    speaker
    PRIVATE
    neutts::neutts
)
