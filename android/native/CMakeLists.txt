# The two native parts, built from pinned sources:
#   alfa_js   QuickJS-ng, running the packaged Alfa modules (no files, no network)
#   alfa_llm  llama.cpp, running a model file the user imported
# Used by the Android build and, for the JVM tests, by a plain cmake build on Linux:
#   cmake -S android/native -B <dir> -DCMAKE_BUILD_TYPE=Release && cmake --build <dir>
cmake_minimum_required(VERSION 3.22)
project(alfa_native LANGUAGES C CXX)
set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

include(FetchContent)
# A folder with the same sources, already unpacked, for a build without network
set(ALFA_LLAMA_DIR "$ENV{ALFA_LLAMA_DIR}" CACHE PATH "llama.cpp v1.2.0 source folder")
set(ALFA_QUICKJS_DIR "$ENV{ALFA_QUICKJS_DIR}" CACHE PATH "quickjs-ng v0.19.0 source folder")
if(ALFA_LLAMA_DIR)
  set(FETCHCONTENT_SOURCE_DIR_LLAMA "${ALFA_LLAMA_DIR}" CACHE PATH "" FORCE)
endif()
if(ALFA_QUICKJS_DIR)
  set(FETCHCONTENT_SOURCE_DIR_QUICKJS "${ALFA_QUICKJS_DIR}" CACHE PATH "" FORCE)
endif()
FetchContent_Declare(llama
  URL https://github.com/ggml-org/llama.cpp/archive/d05926e610eaa78888e7ef07e34e8c2d3faa8a6c.tar.gz
  URL_HASH SHA256=b84aaf0b60519845d5a929d1fbb4bbd567d4a1fb0a43996a7400a86c025e0947)
FetchContent_Declare(quickjs
  URL https://github.com/quickjs-ng/quickjs/archive/1be9d97be830a174ac53ff64fa3d819d264c62df.tar.gz
  URL_HASH SHA256=99e20b45dc75293abad3a795957de1a5302e16bdbc707c93550aaf20c9891baf
  SOURCE_SUBDIR no-build)

set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_IS_DEV OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
if(ANDROID)
  # one build per CPU generation, chosen on the phone when the app runs
  set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
  set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
  # KleidiAI is fetched by its own build; the plain ARM code is used until it
  # has been measured on a phone
  set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
  set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
  add_link_options(-Wl,-z,max-page-size=16384)
endif()

FetchContent_MakeAvailable(llama)
# Only QuickJS's engine is compiled: not its command line tools, nor
# quickjs-libc, which would give scripts files and processes. SOURCE_SUBDIR
# names a folder without a CMakeLists.txt, so nothing else of it is built.
FetchContent_MakeAvailable(quickjs)

add_library(alfa_js SHARED alfa_js.cpp
  ${quickjs_SOURCE_DIR}/quickjs.c ${quickjs_SOURCE_DIR}/libregexp.c
  ${quickjs_SOURCE_DIR}/libunicode.c ${quickjs_SOURCE_DIR}/dtoa.c)
target_include_directories(alfa_js PRIVATE ${quickjs_SOURCE_DIR})
target_compile_definitions(alfa_js PRIVATE _GNU_SOURCE)
target_compile_options(alfa_js PRIVATE -fvisibility=hidden $<$<COMPILE_LANGUAGE:C>:-w> -funsigned-char)
target_link_libraries(alfa_js PRIVATE m)

add_library(alfa_llm SHARED alfa_llm.cpp)
target_compile_options(alfa_llm PRIVATE -fvisibility=hidden)
target_link_libraries(alfa_llm PRIVATE llama)
if(ANDROID)
  target_link_libraries(alfa_llm PRIVATE log)
else()
  find_package(JNI REQUIRED)
  target_include_directories(alfa_js PRIVATE ${JNI_INCLUDE_DIRS})
  target_include_directories(alfa_llm PRIVATE ${JNI_INCLUDE_DIRS})
endif()
