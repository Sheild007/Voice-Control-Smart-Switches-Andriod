#!/bin/bash

# Smart Home MQTT Client Runner Script
# Sets up library path and runs the client

echo "🚀 Starting Smart Home MQTT Listener..."
echo "📦 Setting up library path..."

# Set library path for Paho MQTT
export LD_LIBRARY_PATH=/usr/local/lib64:$LD_LIBRARY_PATH

# Run the client
./mqtt_client
