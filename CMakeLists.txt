cmake_minimum_required(VERSION 3.10)
project(SmartHomeMQTTClient)

# Set C++ standard
set(CMAKE_CXX_STANDARD 14)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Find required packages
find_package(PkgConfig REQUIRED)
pkg_check_modules(PAHO_MQTT REQUIRED libpaho-mqttpp3)

# Add executable
add_executable(mqtt_client mqtt_client.cpp)

# Link libraries
target_link_libraries(mqtt_client ${PAHO_MQTT_LIBRARIES})
target_include_directories(mqtt_client PRIVATE ${PAHO_MQTT_INCLUDE_DIRS})
target_compile_options(mqtt_client PRIVATE ${PAHO_MQTT_CFLAGS_OTHER})

# Print instructions
message(STATUS "=== Smart Home MQTT Client ===")
message(STATUS "To build and run:")
message(STATUS "  mkdir build && cd build")
message(STATUS "  cmake ..")
message(STATUS "  make")
message(STATUS "  ./mqtt_client")
message(STATUS "===============================")
