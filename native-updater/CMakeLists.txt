cmake_minimum_required(VERSION 3.20)
project(L2HubCompanionsUpdater LANGUAGES CXX)
add_executable(L2Hub-AI-Companions WIN32 main.cpp)
target_compile_features(L2Hub-AI-Companions PRIVATE cxx_std_17)
target_compile_definitions(L2Hub-AI-Companions PRIVATE UNICODE _UNICODE WIN32_LEAN_AND_MEAN)
target_link_libraries(L2Hub-AI-Companions PRIVATE
  comctl32 shell32 ole32 winhttp bcrypt shlwapi comdlg32
)
if(MSVC)
  target_compile_options(L2Hub-AI-Companions PRIVATE /W4 /permissive- /EHsc /utf-8)
  set_property(TARGET L2Hub-AI-Companions PROPERTY MSVC_RUNTIME_LIBRARY "MultiThreaded")
endif()
