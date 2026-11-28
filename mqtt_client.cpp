#include <iostream>
#include <string>
#include <chrono>
#include <thread>
#include <signal.h>
#include <ctime>
#include <iomanip>
#include <sstream>
#include "mqtt/async_client.h"

// MQTT Configuration - Same as Android app
const std::string MQTT_BROKER_URL = "tcp://broker.hivemq.com:1883";
const std::string CLIENT_ID = "SmartHomeCPP_" + std::to_string(std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::system_clock::now().time_since_epoch()).count());
const std::string LIGHT_TOPIC = "home/light";
const std::string FAN_TOPIC = "home/fan";
const int QOS = 1;

// Global flag for graceful shutdown
volatile bool running = true;

// Signal handler for Ctrl+C
void signalHandler(int signum)
{
    std::cout << "\nInterrupt signal (" << signum << ") received. Shutting down gracefully..." << std::endl;
    running = false;
}

// Get current timestamp string
std::string getCurrentTimestamp()
{
    auto now = std::chrono::system_clock::now();
    auto time_t = std::chrono::system_clock::to_time_t(now);
    auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(now.time_since_epoch()) % 1000;

    std::stringstream ss;
    ss << std::put_time(std::localtime(&time_t), "%Y-%m-%d %H:%M:%S");
    ss << '.' << std::setfill('0') << std::setw(3) << ms.count();
    return ss.str();
}

// Callback class for MQTT events
class MqttCallback : public virtual mqtt::callback
{
private:
    mqtt::async_client &client_;

public:
    MqttCallback(mqtt::async_client &client) : client_(client) {}

    // Connection lost callback
    void connection_lost(const std::string &cause) override
    {
        std::cout << "["
                  << getCurrentTimestamp()
                  << "] Connection lost";
        if (!cause.empty())
        {
            std::cout << " - Cause: " << cause;
        }
        std::cout << std::endl;
        std::cout << "Attempting to reconnect..." << std::endl;
    }

    // Message arrived callback - This is where we receive mobile app responses
    void message_arrived(mqtt::const_message_ptr msg) override
    {
        std::string topic = msg->get_topic();
        std::string payload = msg->to_string();
        std::string timestamp = getCurrentTimestamp();

        // Display received message with formatting
        std::cout << "\n[" << timestamp << "] MOBILE APP RESPONSE:" << std::endl;
        std::cout << "   Topic: " << topic << std::endl;
        std::cout << "   Command: " << payload << std::endl;

        // Parse and display device state
        if (topic == LIGHT_TOPIC)
        {
            if (payload == "turn_on")
            {
                std::cout << "   Light: ON" << std::endl;
            }
            else if (payload == "turn_off")
            {
                std::cout << "   Light: OFF" << std::endl;
            }
            else
            {
                std::cout << "   Light: " << payload << std::endl;
            }
        }
        else if (topic == FAN_TOPIC)
        {
            if (payload == "turn_on")
            {
                std::cout << "   Fan: ON" << std::endl;
            }
            else if (payload == "turn_off")
            {
                std::cout << "   Fan: OFF" << std::endl;
            }
            else
            {
                std::cout << "   Fan: " << payload << std::endl;
            }
        }
        else
        {
            std::cout << "   Unknown device: " << payload << std::endl;
        }

        std::cout << "   -------------------------------" << std::endl;
    }

    // Delivery complete callback
    void delivery_complete(mqtt::delivery_token_ptr token) override
    {
        // std::cout << "Message delivery complete" << std::endl;
    }
};

// Action listener for connection events
class ActionListener : public virtual mqtt::iaction_listener
{
private:
    std::string name_;

public:
    ActionListener(const std::string &name) : name_(name) {}

    void on_failure(const mqtt::token &tok) override
    {
        std::cout << "[" << getCurrentTimestamp() << "] " << name_ << " failed" << std::endl;
    }

    void on_success(const mqtt::token &tok) override
    {
        std::cout << "[" << getCurrentTimestamp() << "] " << name_ << " succeeded" << std::endl;
    }
};

int main()
{
    std::cout << "Smart Home MQTT Listener - C++ Client" << std::endl;
    std::cout << "=========================================" << std::endl;
    std::cout << "Broker: " << MQTT_BROKER_URL << std::endl;
    std::cout << "Client ID: " << CLIENT_ID << std::endl;
    std::cout << "Listening to topics: " << LIGHT_TOPIC << ", " << FAN_TOPIC << std::endl;
    std::cout << "=========================================" << std::endl;

    // Set up signal handler for graceful shutdown
    signal(SIGINT, signalHandler);

    try
    {
        // Create MQTT client
        mqtt::async_client client(MQTT_BROKER_URL, CLIENT_ID);

        // Create callback
        MqttCallback callback(client);
        client.set_callback(callback);

        // Connection options
        mqtt::connect_options connOpts;
        connOpts.set_keep_alive_interval(20);
        connOpts.set_clean_session(true);
        connOpts.set_automatic_reconnect(true);

        std::cout << "[" << getCurrentTimestamp() << "] Connecting to MQTT broker..." << std::endl;

        // Connect to broker
        auto connTok = client.connect(connOpts);
        connTok->wait();

        std::cout << "[" << getCurrentTimestamp() << "] Successfully connected to MQTT broker!" << std::endl;

        // Subscribe to topics
        std::cout << "[" << getCurrentTimestamp() << "] Subscribing to device topics..." << std::endl;

        auto lightSubTok = client.subscribe(LIGHT_TOPIC, QOS);
        lightSubTok->wait();
        std::cout << "Subscribed to " << LIGHT_TOPIC << std::endl;

        auto fanSubTok = client.subscribe(FAN_TOPIC, QOS);
        fanSubTok->wait();
        std::cout << "Subscribed to " << FAN_TOPIC << std::endl;

        std::cout << "\nReady to receive mobile app commands!" << std::endl;
        std::cout << "Control your devices from the Android app and watch the responses here." << std::endl;
        std::cout << "Press Ctrl+C to exit gracefully.\n"
                  << std::endl;

        // Main loop - wait for messages
        while (running)
        {
            std::this_thread::sleep_for(std::chrono::milliseconds(100));
        }

        std::cout << "\nShutting down..." << std::endl;

        // Unsubscribe from topics
        std::cout << "Unsubscribing from topics..." << std::endl;
        auto lightUnsubTok = client.unsubscribe(LIGHT_TOPIC);
        lightUnsubTok->wait();

        auto fanUnsubTok = client.unsubscribe(FAN_TOPIC);
        fanUnsubTok->wait();

        // Disconnect
        std::cout << "Disconnecting from broker..." << std::endl;
        auto disconnTok = client.disconnect();
        disconnTok->wait();

        std::cout << "Disconnected successfully. Goodbye!" << std::endl;
    }
    catch (const mqtt::exception &exc)
    {
        std::cerr << "MQTT Error: " << exc.what() << std::endl;
        return 1;
    }
    catch (const std::exception &exc)
    {
        std::cerr << "Error: " << exc.what() << std::endl;
        return 1;
    }

    return 0;
}
