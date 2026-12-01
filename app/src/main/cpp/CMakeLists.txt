cmake_minimum_required(VERSION 3.22.1)
project("sonteen_sensi")

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -O2 -fvisibility=hidden -ffunction-sections -fdata-sections")
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,--gc-sections -Wl,--strip-all")
set(CMAKE_EXE_LINKER_FLAGS "${CMAKE_EXE_LINKER_FLAGS} -Wl,--gc-sections -Wl,--strip-all -pie -fPIE")

# 1. Anti-Tamper & Auth Guard Library (JNI)
add_library(son_guard SHARED anti_tamper.cpp)
find_library(log-lib log)
target_link_libraries(son_guard ${log-lib})

# 2. Root External Memory Daemon (Build เป็น .so เพื่อฝังใน lib/arm64-v8a แล้วคัดลอกไปรันผ่าน su)
add_executable(son_daemon son_daemon.cpp)
set_target_properties(son_daemon PROPERTIES
    OUTPUT_NAME "son_daemon"
    PREFIX "lib"
    SUFFIX ".so"
)
target_link_libraries(son_daemon ${log-lib})
