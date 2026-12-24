cmake_minimum_required(VERSION 3.22.1)
project(keystm_audio)

find_package(oboe REQUIRED CONFIG)

add_library(keystm_audio SHARED audio_engine.cpp)

target_compile_features(keystm_audio PRIVATE cxx_std_17)
target_compile_options(keystm_audio PRIVATE -O3 -Wall -Wextra -Werror=return-type)
target_link_libraries(keystm_audio PRIVATE oboe::oboe log android)
