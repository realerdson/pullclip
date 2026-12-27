# LAME 3.100 (LGPL-2.0, lame/COPYING), only its encoder, for PullClip's MP3 option.
cmake_minimum_required(VERSION 3.22.1)
project(pullclip_lame C)

file(GLOB LAME_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/lame/libmp3lame/*.c)
add_library(pullclip_lame SHARED lame_jni.c ${LAME_SOURCES})
target_include_directories(pullclip_lame PRIVATE lame/include lame/libmp3lame)
target_compile_definitions(pullclip_lame PRIVATE STDC_HEADERS HAVE_STDINT_H HAVE_LIMITS_H HAVE_ERRNO_H
    # configure would put this in config.h.
    ieee754_float32_t=float)
target_compile_options(pullclip_lame PRIVATE -O2 -w)
# Aligned for phones with 16 KB memory pages (also the NDK's default since r28).
target_link_options(pullclip_lame PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(pullclip_lame m)
