# Voice-Controlled Smart Switches

Say "Marvin", ask for the light on or off, and an Android phone tells an ESP32 to switch it over MQTT.

## What it does

- Listens for the word "Marvin" using Android's speech recognizer, in a foreground service.
- On hearing it, replies "I am listening" and opens a session with the Gemini Live API, streaming microphone audio to it.
- Gemini calls a `control_light(action: "on" | "off")` tool.
- The app publishes `turn_on` or `turn_off` to the MQTT topic `home/light`.
- An ESP32 subscribed to that topic drives GPIO 2 high or low.

The app also has manual switches for a light and a fan, and a **Start Voice** button that talks to Gemini without the wake word.

```mermaid
flowchart LR
    A[Microphone] --> B["Android SpeechRecognizer<br/>waits for 'Marvin'"]
    B --> C["Gemini Live API<br/>(WebSocket, 16 kHz audio)"]
    C -- "control_light tool call" --> D[Android app]
    C -- spoken reply --> E[Speaker]
    D -- "turn_on / turn_off<br/>topic home/light" --> F[MQTT broker]
    F --> G[ESP32]
    G --> H["GPIO 2<br/>(LED or relay input)"]
```

## Why

A phone and an ESP32 are enough to try voice-controlled switching: the phone provides the microphone, speech and network, and the ESP32 only has to follow two MQTT messages. The language model interprets the request, and the firmware stays small.

## How to use it

1. Open the app and tap the refresh button to connect to the MQTT broker.
2. Tap **Start Listening** and allow microphone access.
3. Say "Marvin" and wait for "I am listening".
4. Say "Hey Marvin, turn on the light" or "Hey Marvin, turn off the light".

The Gemini session closes after 15 seconds; the app says "okay bye" and goes back to waiting for "Marvin".

### MQTT messages

| Topic        | Payload                 | ESP32 behaviour                                   |
|--------------|-------------------------|---------------------------------------------------|
| `home/light` | `turn_on` / `turn_off`  | Sets GPIO 2 high / low. Also accepts `toggle`.    |
| `home/fan`   | `turn_on` / `turn_off`  | Prints the message only; no fan output is wired.  |

The ESP32 also publishes `online` to `home/esp32/status` when it connects. Voice commands control the light only.

## Setup

### Android app

Requirements: Android Studio, JDK 17 or newer, Android SDK 36, and a device with Android 7.0 (API 24) or newer that has a speech recognition service.

1. Create a Gemini API key at <https://aistudio.google.com/apikey>.
2. Put it in `API_KEY` in `app/src/main/java/com/example/smartswicthes/LiveAPIClient.java`. The key is a source constant, so do not commit that edit.
3. Build and install:

   ```sh
   ./gradlew installDebug
   ```

The model is set in the same file (`models/gemini-2.0-flash-exp`). It is an experimental model, so check that it is still available to your key.

### ESP32

Requirements: Arduino IDE (or another Arduino toolchain) with ESP32 board support and the `PubSubClient` library. The sketch was written with an ESP32-S3 in mind.

1. Copy `secrets.h.example` to `secrets.h` and enter your WiFi name and password.
2. Upload `esp32_mqtt_subscriber.ino`. If the Arduino IDE moves the sketch into its own folder, move `secrets.h` there too.
3. Open the serial monitor at 115200 baud to watch messages arrive.

GPIO 2 is the output. If you connect a relay module, check whether it is active-high or active-low and follow mains-voltage safety practice.

### MQTT broker

Both sides default to the public broker `broker.hivemq.com:1883`. Change `MQTT_BROKER_URL` in `MainActivity.java` and `mqtt_server` in the sketch to use another one. Neither side sends a username or password, so an authenticated broker needs code changes.

> **Warning:** on a public broker, anyone who knows the topic can read your messages and switch your device, and the traffic is not encrypted. Use it for testing only.

### Desktop test listener (optional)

`mqtt_client.cpp` prints messages on both topics. It needs the Eclipse Paho MQTT C++ library:

```sh
make
./run_mqtt_client.sh
```
