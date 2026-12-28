cmake_minimum_required(VERSION 3.22.1)
project(tinykey C)

set(TINYASR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../../Vendor/tinyasr)
add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES IMPORTED_LOCATION ${TINYASR}/android/${ANDROID_ABI}/libtinyasr.a)

add_library(tinykey SHARED tinykey.c)
target_include_directories(tinykey PRIVATE ${TINYASR}/include)
target_compile_options(tinykey PRIVATE -Wall -Wextra -Wno-unused-parameter -fvisibility=hidden)
target_link_options(tinykey PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
target_link_libraries(tinykey tinyasr android log m dl)
