#include <WiFi.h>
#include <PubSubClient.h>

// WiFi credentials
// Kept in an untracked file so the credentials never reach version control.
#include "secrets.h"

// MQTT broker details
const char* mqtt_server = "broker.hivemq.com"; // Public HiveMQ broker
const int mqtt_port = 1883;
const char* light_topic = "home/light"; // Light control topic (same as Android app)
const char* fan_topic = "home/fan";     // Fan control topic (same as Android app)

WiFiClient espClient;
PubSubClient client(espClient);

const int ledPin = 2;  // GPIO 2 for built-in LED on ESP32-S3
bool ledState = false;

// Function to handle received MQTT messages
void callback(char* topic, byte* message, unsigned int length) {
  Serial.print("📨 Message arrived [");
  Serial.print(topic);
  Serial.print("] ");

  String msg;
  for (int i = 0; i < length; i++) {
    msg += (char)message[i];
  }
  Serial.println(msg);

  // Control LED based on message from Android app
  String topicStr = String(topic);
  
  if (topicStr == light_topic) {
    if (msg == "turn_on") {
      digitalWrite(ledPin, HIGH);
      ledState = true;
      Serial.println("💡 LED -> ON (GPIO 2)");
    } else if (msg == "turn_off") {
      digitalWrite(ledPin, LOW);
      ledState = false;
      Serial.println("💡 LED -> OFF (GPIO 2)");
    } else if (msg == "toggle") {
      ledState = !ledState;
      digitalWrite(ledPin, ledState ? HIGH : LOW);
      Serial.println(ledState ? "💡 LED -> TOGGLED ON (GPIO 2)" : "💡 LED -> TOGGLED OFF (GPIO 2)");
    }
  } else if (topicStr == fan_topic) {
    // Handle fan commands (you can add another GPIO for fan control)
    Serial.print("🌀 Fan command received: ");
    Serial.println(msg);
    // Add fan control logic here if needed
  }
}

void reconnect() {
  // Reconnect until success
  while (!client.connected()) {
    Serial.print("🔄 Attempting MQTT connection...");
    
    // Create a random client ID
    String clientId = "ESP32S3Client-";
    clientId += String(random(0xffff), HEX);
    
    if (client.connect(clientId.c_str())) {
      Serial.println(" ✅ Connected!");
      
      // Subscribe to both topics
      client.subscribe(light_topic);
      client.subscribe(fan_topic);
      
      Serial.println("📡 Subscribed to topics:");
      Serial.println("   - " + String(light_topic));
      Serial.println("   - " + String(fan_topic));
      
      // Send online status
      client.publish("home/esp32/status", "online");
      
    } else {
      Serial.print(" ❌ Failed, rc=");
      Serial.print(client.state());
      Serial.println(" - Retrying in 5 seconds...");
      delay(5000);
    }
  }
}

void setup() {
  Serial.begin(115200);
  delay(1000);
  
  Serial.println("\n🚀 ESP32-S3 MQTT LED Controller Starting...");
  
  // Configure LED pin
  pinMode(ledPin, OUTPUT);
  digitalWrite(ledPin, LOW); // Start with LED off
  
  // Connect to WiFi
  WiFi.begin(ssid, password);
  Serial.print("📶 Connecting to WiFi");
  
  while (WiFi.status() != WL_CONNECTED) {
    delay(500);
    Serial.print(".");
  }
  
  Serial.println();
  Serial.println("✅ WiFi connected!");
  Serial.print("📍 IP address: ");
  Serial.println(WiFi.localIP());
  Serial.print("📡 Signal strength: ");
  Serial.print(WiFi.RSSI());
  Serial.println(" dBm");
  
  // Configure MQTT
  client.setServer(mqtt_server, mqtt_port);
  client.setCallback(callback);
  
  Serial.println("🔧 MQTT configured");
  Serial.println("🎯 Broker: " + String(mqtt_server) + ":" + String(mqtt_port));
}

void loop() {
  // Ensure MQTT connection
  if (!client.connected()) {
    reconnect();
  }
  
  // Process MQTT messages
  client.loop();
  
  // Optional: Blink LED briefly every 30 seconds to show it's alive
  static unsigned long lastBlink = 0;
  if (millis() - lastBlink > 30000) {
    if (!ledState) { // Only blink if LED is currently off
      digitalWrite(ledPin, HIGH);
      delay(100);
      digitalWrite(ledPin, LOW);
      Serial.println("💓 Heartbeat blink");
    }
    lastBlink = millis();
  }
  
  // Small delay to prevent watchdog issues
  delay(10);
}
