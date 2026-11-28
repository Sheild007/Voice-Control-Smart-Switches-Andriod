# Simple Makefile for MQTT Client
# Requires: Eclipse Paho MQTT C++ library

CXX = g++
CXXFLAGS = -std=c++17 -Wall -O2 -I/usr/local/include
LDFLAGS = -L/usr/local/lib64 -lpaho-mqttpp3 -lpaho-mqtt3as -pthread

TARGET = mqtt_client
SOURCE = mqtt_client.cpp

all: $(TARGET)

$(TARGET): $(SOURCE)
	@echo "🔨 Building Smart Home MQTT Client..."
	$(CXX) $(CXXFLAGS) -o $(TARGET) $(SOURCE) $(LDFLAGS)
	@echo "✅ Build complete! Run with: ./$(TARGET)"

clean:
	rm -f $(TARGET)

install-deps:
	@echo "📦 Installing Eclipse Paho MQTT C++ library..."
	@echo "On Ubuntu/Debian:"
	@echo "  sudo apt-get update"
	@echo "  sudo apt-get install libpaho-mqtt-dev libpaho-mqttpp-dev"
	@echo ""
	@echo "On macOS:"
	@echo "  brew install paho-mqtt-cpp"
	@echo ""
	@echo "On other systems, build from source:"
	@echo "  https://github.com/eclipse/paho.mqtt.cpp"

run: $(TARGET)
	./$(TARGET)

.PHONY: all clean install-deps run
