cmake_minimum_required(VERSION 3.22)
project(jalase_minutes LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
foreach(option BUILD_SHARED_LIBS LLAMA_BUILD_COMMON LLAMA_BUILD_TESTS LLAMA_BUILD_EXAMPLES
        LLAMA_BUILD_TOOLS LLAMA_BUILD_SERVER LLAMA_CURL GGML_NATIVE GGML_OPENMP
        GGML_LLAMAFILE GGML_BACKEND_DL GGML_AVX GGML_AVX2 GGML_FMA GGML_F16C)
    set(${option} OFF CACHE BOOL "" FORCE)
endforeach()
add_subdirectory("${LLAMA_SOURCE}" llama-build EXCLUDE_FROM_ALL)
add_library(jalase_minutes SHARED minutes.cpp)
target_link_libraries(jalase_minutes PRIVATE llama android log)
target_link_options(jalase_minutes PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--exclude-libs,ALL")
