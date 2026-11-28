package com.example.smartswicthes;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import com.google.android.material.button.MaterialButton;

import androidx.annotation.RequiresApi;
import androidx.annotation.RequiresPermission;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.switchmaterial.SwitchMaterial;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

/**
 * Smart Home Controller MainActivity
 *
 * A professional Android application for controlling IoT smart devices
 * through MQTT protocol with real-time bidirectional communication.
 *
 * Features:
 * - Control Light and Fan devices
 * - Real-time status updates
 * - Automatic reconnection handling
 * - Professional Material Design UI
 * - Voice control with wake word "Marvin"
 * - Error handling and user feedback
 */
public class MainActivity extends AppCompatActivity {

    private static final String TAG = "SmartHomeController";

    private static final String MQTT_BROKER_URL = "tcp://broker.hivemq.com:1883";
    private static final String CLIENT_ID = "SmartHomeApp_" + System.currentTimeMillis();
    private static final String LIGHT_TOPIC = "home/light";
    private static final String FAN_TOPIC = "home/fan";
    private static final String COMMAND_ON = "turn_on";
    private static final String COMMAND_OFF = "turn_off";
    private static final int PERMISSION_REQUEST_RECORD_AUDIO = 100;
    private static final int RECONNECTION_DELAY = 5000;
    private static final long WEBSOCKET_TIMEOUT_MS = 15000;

    private MqttClient mqttClient;
    private boolean isConnected = false;
    private boolean isConnecting = false;

    private SwitchMaterial lightSwitch;
    private SwitchMaterial fanSwitch;
    private TextView lightStatus;
    private TextView fanStatus;
    private TextView connectionStatus;
    private View connectionIndicator;
    private MaterialButton refreshButton;
    private ProgressBar loadingProgress;
    private ImageView lightIcon;
    private ImageView fanIcon;
    private MaterialButton startVoiceButton;
    private TextView voiceStatus;
    private MaterialButton startSpeechRecognitionButton;
    private TextView speechRecognitionStatus;
    
    private LiveAPIClient liveAPIClient;
    private AudioRecorder audioRecorder;
    private AudioPlayer audioPlayer;
    private boolean isVoiceActive = false;
    
    private Intent audioServiceIntent;
    private boolean isSpeechRecognitionRunning = false;
    
    private TextToSpeech textToSpeech;
    private boolean isTTSReady = false;
    private boolean isWaitingForTTS = false;
    
    private boolean lightState = false;
    private boolean fanState = false;

    private Handler mainHandler = new Handler(Looper.getMainLooper());
    private Handler reconnectionHandler = new Handler(Looper.getMainLooper());
    private Runnable reconnectionRunnable;
    private Handler websocketTimeoutHandler = new Handler(Looper.getMainLooper());
    private Runnable websocketTimeoutRunnable;

    /**
     * Called when the activity is first created.
     * Initializes all components and sets up the UI.
     *
     * @param savedInstanceState If the activity is being re-initialized after previously
     *                          being shut down, this contains the saved state.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            setContentView(R.layout.activity_main);

            initializeViews();
            setupClickListeners();
            initializeMqttClient();
            initializeVoiceControl();
            initializeSpeechRecognitionService();
            initializeTextToSpeech();

            updateConnectionStatus("Tap refresh to connect", false);
            Log.d(TAG, "MainActivity initialized successfully");

        } catch (Exception e) {
            Log.e(TAG, "Error in onCreate", e);
            Toast.makeText(this, "Error initializing app: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Initializes all UI components and sets up view references.
     * Validates that all required views are present and sets initial states.
     *
     * @throws Exception if required views are not found in the layout
     */
    private void initializeViews() throws Exception {
        try {
            lightSwitch = findViewById(R.id.lightSwitch);
            fanSwitch = findViewById(R.id.fanSwitch);
            lightStatus = findViewById(R.id.lightStatus);
            fanStatus = findViewById(R.id.fanStatus);
            connectionStatus = findViewById(R.id.connectionStatus);
            connectionIndicator = findViewById(R.id.connectionIndicator);
            refreshButton = findViewById(R.id.refreshButton);
            loadingProgress = findViewById(R.id.loadingProgress);
            lightIcon = findViewById(R.id.lightIcon);
            fanIcon = findViewById(R.id.fanIcon);
            startVoiceButton = findViewById(R.id.startVoiceButton);
            voiceStatus = findViewById(R.id.voiceStatus);
            startSpeechRecognitionButton = findViewById(R.id.startSpeechRecognitionButton);
            speechRecognitionStatus = findViewById(R.id.speechRecognitionStatus);

            if (lightSwitch == null || fanSwitch == null || lightStatus == null ||
                    fanStatus == null || connectionStatus == null || connectionIndicator == null) {
                throw new RuntimeException("One or more required views not found in layout");
            }

            runOnUiThread(() -> {
                if (lightStatus != null) {
                    lightStatus.setText("OFF");
                }
                if (fanStatus != null) {
                    fanStatus.setText("OFF");
                }
                if (lightSwitch != null) {
                    lightSwitch.setChecked(false);
                }
                if (fanSwitch != null) {
                    fanSwitch.setChecked(false);
                }
                if (connectionStatus != null) {
                    connectionStatus.setText("Initializing...");
                }

                Handler delayHandler = new Handler(Looper.getMainLooper());
                delayHandler.postDelayed(() -> {
                    updateDeviceStatus(LIGHT_TOPIC, false);
                    updateDeviceStatus(FAN_TOPIC, false);
                    updateConnectionStatus("Initializing...", false);
                }, 100);
            });

            Log.d(TAG, "Views initialized successfully");

        } catch (Exception e) {
            Log.e(TAG, "Error initializing views", e);
            throw e;
        }
    }

    /**
     * Sets up click listeners for all interactive UI components.
     * Configures listeners for switches, buttons, and other interactive elements.
     */
    private void setupClickListeners() {
        try {
            if (lightSwitch != null) {
                lightSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (buttonView.isPressed()) {
                        controlDevice(LIGHT_TOPIC, isChecked);
                    }
                });
            }

            if (fanSwitch != null) {
                fanSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (buttonView.isPressed()) {
                        controlDevice(FAN_TOPIC, isChecked);
                    }
                });
            }

            if (refreshButton != null) {
                refreshButton.setOnClickListener(v -> {
                    Log.d(TAG, "Refresh button clicked");
                    animateRefreshButton();
                    if (!isConnected && !isConnecting) {
                        Log.d(TAG, "Starting connection from refresh button");
                        connectToBroker();
                    } else {
                        Log.d(TAG, "Already connected or connecting");
                        showSnackbar("Already connected to broker");
                    }
                });
            } else {
                Log.e(TAG, "Refresh button is null!");
            }
            
            if (startVoiceButton != null) {
                startVoiceButton.setOnClickListener(v -> {
                    if (!isVoiceActive) {
                        startVoiceControl();
                    } else {
                        stopVoiceControl();
                    }
                });
            }
            
            if (startSpeechRecognitionButton != null) {
                startSpeechRecognitionButton.setOnClickListener(v -> {
                    if (!isSpeechRecognitionRunning) {
                        startSpeechRecognitionService();
                    } else {
                        stopSpeechRecognitionService();
                    }
                });
            }

            Log.d(TAG, "Click listeners set up successfully");
        } catch (Exception e) {
            Log.e(TAG, "Error setting up click listeners", e);
        }
    }

    /**
     * Initializes the MQTT client with proper configuration.
     * Sets up the client with memory persistence and callback handler.
     */
    private void initializeMqttClient() {
        try {
            MemoryPersistence persistence = new MemoryPersistence();
            mqttClient = new MqttClient(MQTT_BROKER_URL, CLIENT_ID, persistence);
            mqttClient.setCallback(mqttCallback);
            Log.d(TAG, "MQTT client initialized successfully");
        } catch (Exception e) {
            Log.e(TAG, "Error initializing MQTT client", e);
            showSnackbar("Error initializing MQTT client: " + e.getMessage());
        }
    }

    /**
     * Connects to the MQTT broker with comprehensive error handling.
     * Handles connection state management, network checks, and reconnection logic.
     */
    private void connectToBroker() {
        Log.d(TAG, "connectToBroker() called");

        if (mqttClient == null) {
            Log.e(TAG, "MQTT client is null, reinitializing...");
            initializeMqttClient();
            if (mqttClient == null) {
                updateConnectionStatus("MQTT initialization failed", false);
                showSnackbar("MQTT client initialization failed");
                return;
            }
        }

        try {
            if (mqttClient.isConnected()) {
                Log.d(TAG, "MQTT client is already connected, disconnecting first...");
                mqttClient.disconnect();
                isConnected = false;
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    Log.w(TAG, "Sleep interrupted", ie);
                }
            }
        } catch (MqttException e) {
            Log.w(TAG, "Error checking/disconnecting existing connection", e);
            try {
                if (mqttClient != null) {
                    try {
                        mqttClient.disconnect();
                    } catch (Exception ignore) {
                    }
                }
            } catch (Exception e2) {
                Log.e(TAG, "Error cleaning up client", e2);
            }
            mqttClient = null;
            initializeMqttClient();
            isConnected = false;
        }

        if (isConnecting || isConnected) {
            Log.d(TAG, "Already connecting or connected, skipping");
            return;
        }

        if (!isNetworkAvailable()) {
            Log.d(TAG, "No network available");
            updateConnectionStatus("No internet connection", false);
            scheduleReconnection();
            return;
        }

        Log.d(TAG, "Starting MQTT connection...");
        isConnecting = true;
        showLoadingIndicator(true);
        updateConnectionStatus("Connecting to broker...", false);

        new Thread(() -> {
            try {
                MqttConnectOptions options = new MqttConnectOptions();
                options.setAutomaticReconnect(true);
                options.setCleanSession(false);
                options.setConnectionTimeout(10);
                options.setKeepAliveInterval(20);

                mqttClient.connect(options);

                mainHandler.post(() -> {
                    isConnecting = false;
                    isConnected = true;
                    showLoadingIndicator(false);
                    updateConnectionStatus("Connected to broker", true);

                    subscribeToTopics();

                    showSnackbar("Successfully connected to MQTT broker!");
                    Log.d(TAG, "Connected to MQTT broker successfully");
                });

            } catch (MqttException e) {
                final boolean needsReinit = e.getMessage() != null && 
                    (e.getMessage().contains("client is connect") || 
                     e.getMessage().contains("already connected"));
                
                if (needsReinit) {
                    try {
                        if (mqttClient != null) {
                            try {
                                if (mqttClient.isConnected()) {
                                    mqttClient.disconnect();
                                }
                            } catch (Exception ignore) {
                            }
                        }
                    } catch (Exception cleanupException) {
                        Log.w(TAG, "Error cleaning up client", cleanupException);
                    }
                    mqttClient = null;
                    initializeMqttClient();
                } else {
                    try {
                        if (mqttClient != null && mqttClient.isConnected()) {
                            Log.d(TAG, "Cleaning up connected client after failure");
                            mqttClient.disconnect();
                        }
                    } catch (Exception cleanupException) {
                        Log.w(TAG, "Error cleaning up client", cleanupException);
                    }
                }
                
                mainHandler.post(() -> {
                    isConnecting = false;
                    isConnected = false;
                    showLoadingIndicator(false);
                    updateConnectionStatus("Connection failed", false);

                    String errorMsg = "Failed to connect";
                    if (e.getMessage() != null) {
                        String exceptionMsg = e.getMessage();
                        if (exceptionMsg.contains("timeout")) {
                            errorMsg = "Connection timeout. Check network.";
                        } else if (exceptionMsg.contains("client is connect") || exceptionMsg.contains("already connected")) {
                            errorMsg = "Connection failed: client state error. Try again.";
                        } else {
                            errorMsg = "Connection failed: " + exceptionMsg;
                        }
                    }

                    showSnackbar(errorMsg);
                    Log.e(TAG, "Connection failed", e);
                    scheduleReconnection();
                });
            } catch (Exception e) {
                try {
                    if (mqttClient != null && mqttClient.isConnected()) {
                        Log.d(TAG, "Cleaning up connected client after unexpected error");
                        mqttClient.disconnect();
                    }
                } catch (Exception cleanupException) {
                    Log.w(TAG, "Error cleaning up client", cleanupException);
                }
                
                mainHandler.post(() -> {
                    isConnecting = false;
                    isConnected = false;
                    showLoadingIndicator(false);
                    updateConnectionStatus("Unexpected error", false);
                    showSnackbar("Unexpected error: " + e.getMessage());
                    Log.e(TAG, "Unexpected exception", e);
                });
            }
        }).start();
    }

    /**
     * Subscribes to device topics for real-time status updates.
     * Subscribes to both light and fan topics with QoS level 1.
     */
    private void subscribeToTopics() {
        try {
            mqttClient.subscribe(LIGHT_TOPIC, 1);
            mqttClient.subscribe(FAN_TOPIC, 1);
            Log.d(TAG, "Subscribed to device topics");
        } catch (MqttException e) {
            Log.e(TAG, "Failed to subscribe to topics", e);
            showSnackbar("Failed to subscribe to device updates");
        }
    }

    /**
     * Controls a specific device by publishing an MQTT message.
     * Reverts the switch state if not connected to the broker.
     *
     * @param topic The MQTT topic for the device (LIGHT_TOPIC or FAN_TOPIC)
     * @param turnOn True to turn the device on, false to turn it off
     */
    private void controlDevice(String topic, boolean turnOn) {
        if (!isConnected) {
            showSnackbar("Not connected to broker");
            mainHandler.post(() -> updateSwitchState(topic, !turnOn));
            return;
        }

        String command = turnOn ? COMMAND_ON : COMMAND_OFF;
        publishMessage(topic, command);
    }

    /**
     * Publishes an MQTT message to control devices.
     * Provides user feedback and handles errors gracefully.
     *
     * @param topic The MQTT topic to publish to
     * @param message The command message to send (COMMAND_ON or COMMAND_OFF)
     */
    private void publishMessage(String topic, String message) {
        try {
            MqttMessage mqttMessage = new MqttMessage();
            mqttMessage.setPayload(message.getBytes());
            mqttMessage.setQos(1);
            mqttMessage.setRetained(false);

            mqttClient.publish(topic, mqttMessage);

            Log.d(TAG, "Published: " + message + " to " + topic);

            String deviceName = topic.equals(LIGHT_TOPIC) ? "home/light" : "Fan";
            String action = message.equals(COMMAND_ON) ? "turned on" : "turned off";
            showToast(deviceName + " " + action);

        } catch (MqttException e) {
            Log.e(TAG, "Failed to publish message", e);
            showSnackbar("Failed to send command");

            boolean revertState = !message.equals(COMMAND_ON);
            mainHandler.post(() -> updateSwitchState(topic, revertState));
        }
    }

    /**
     * Updates the device status in the UI.
     * Updates text, background color, icon tint, and switch state.
     *
     * @param topic The device topic (LIGHT_TOPIC or FAN_TOPIC)
     * @param isOn True if the device is on, false if off
     */
    private void updateDeviceStatus(String topic, boolean isOn) {
        runOnUiThread(() -> {
            try {
                if (topic.equals(LIGHT_TOPIC)) {
                    lightState = isOn;
                    if (lightStatus != null) {
                        lightStatus.setText(isOn ? "ON" : "OFF");
                        lightStatus.setTextColor(ContextCompat.getColor(this, android.R.color.white));
                        updateStatusBackground(lightStatus, isOn);
                    }
                    if (lightIcon != null) {
                        updateIconTint(lightIcon, isOn);
                    }
                    if (lightSwitch != null) {
                        lightSwitch.setChecked(isOn);
                    }
                } else if (topic.equals(FAN_TOPIC)) {
                    fanState = isOn;
                    if (fanStatus != null) {
                        fanStatus.setText(isOn ? "ON" : "OFF");
                        fanStatus.setTextColor(ContextCompat.getColor(this, android.R.color.white));
                        updateStatusBackground(fanStatus, isOn);
                    }
                    if (fanIcon != null) {
                        updateIconTint(fanIcon, isOn);
                    }
                    if (fanSwitch != null) {
                        fanSwitch.setChecked(isOn);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error updating device status", e);
            }
        });
    }

    /**
     * Updates switch state without triggering change listeners.
     * Used to programmatically update switches without causing command execution.
     *
     * @param topic The device topic (LIGHT_TOPIC or FAN_TOPIC)
     * @param isOn True to set switch on, false to set off
     */
    private void updateSwitchState(String topic, boolean isOn) {
        try {
            SwitchMaterial targetSwitch = topic.equals(LIGHT_TOPIC) ? lightSwitch : fanSwitch;
            if (targetSwitch == null) {
                Log.w(TAG, "Target switch is null for topic: " + topic);
                return;
            }

            targetSwitch.setOnCheckedChangeListener(null);
            targetSwitch.setChecked(isOn);

            if (topic.equals(LIGHT_TOPIC)) {
                lightSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (buttonView.isPressed()) {
                        controlDevice(LIGHT_TOPIC, isChecked);
                    }
                });
            } else {
                fanSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (buttonView.isPressed()) {
                        controlDevice(FAN_TOPIC, isChecked);
                    }
                });
            }
        } catch (Exception e) {
            Log.e(TAG, "Error updating switch state", e);
        }
    }

    /**
     * Updates the status text background color based on device state.
     *
     * @param statusView The TextView to update
     * @param isOn True for green (on) background, false for red (off) background
     */
    private void updateStatusBackground(TextView statusView, boolean isOn) {
        try {
            if (statusView != null) {
                android.graphics.drawable.Drawable background = statusView.getBackground();

                if (background instanceof GradientDrawable) {
                    GradientDrawable gradientBackground = (GradientDrawable) background;
                    int color = ContextCompat.getColor(this, isOn ? R.color.status_on : R.color.status_off);
                    gradientBackground.setColor(color);
                } else {
                    int color = ContextCompat.getColor(this, isOn ? R.color.status_on : R.color.status_off);
                    statusView.setBackgroundColor(color);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error updating status background", e);
        }
    }

    /**
     * Updates icon tint color based on device state.
     *
     * @param icon The ImageView icon to update
     * @param isOn True for status color, false for primary color
     */
    private void updateIconTint(ImageView icon, boolean isOn) {
        try {
            if (icon != null) {
                int color = ContextCompat.getColor(this, isOn ? R.color.status_on : R.color.primary_color);
                icon.setImageTintList(ColorStateList.valueOf(color));
            }
        } catch (Exception e) {
            Log.e(TAG, "Error updating icon tint", e);
        }
    }

    /**
     * Updates the connection status indicator and text.
     * Changes indicator color based on connection state.
     *
     * @param status The status message to display
     * @param connected True if connected, false otherwise
     */
    private void updateConnectionStatus(String status, boolean connected) {
        runOnUiThread(() -> {
            try {
                if (connectionStatus != null) {
                    connectionStatus.setText(status);
                }

                if (connectionIndicator != null) {
                    int indicatorColor;
                    if (connected) {
                        indicatorColor = R.color.connected;
                    } else if (status.contains("Connecting") || status.contains("Reconnecting")) {
                        indicatorColor = R.color.reconnecting;
                    } else {
                        indicatorColor = R.color.disconnected;
                    }

                    android.graphics.drawable.Drawable background = connectionIndicator.getBackground();

                    if (background instanceof GradientDrawable) {
                        GradientDrawable gradientBackground = (GradientDrawable) background;
                        gradientBackground.setColor(ContextCompat.getColor(this, indicatorColor));
                    } else {
                        int color = ContextCompat.getColor(this, indicatorColor);
                        connectionIndicator.setBackgroundColor(color);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error updating connection status", e);
            }
        });
    }

    /**
     * Shows or hides the loading progress indicator.
     *
     * @param show True to show the indicator, false to hide it
     */
    private void showLoadingIndicator(boolean show) {
        runOnUiThread(() -> {
            try {
                if (loadingProgress != null) {
                    loadingProgress.setVisibility(show ? View.VISIBLE : View.GONE);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error showing loading indicator", e);
            }
        });
    }

    /**
     * Animates the refresh button with a rotation animation.
     * Provides visual feedback when the refresh button is clicked.
     */
    @RequiresApi(api = Build.VERSION_CODES.HONEYCOMB)
    private void animateRefreshButton() {
        try {
            if (refreshButton != null) {
                ObjectAnimator rotation = null;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
                    rotation = ObjectAnimator.ofFloat(refreshButton, "rotation", 0f, 360f);
                }
                rotation.setDuration(500);
                rotation.start();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error animating refresh button", e);
        }
    }

    /**
     * Checks if network connectivity is available.
     *
     * @return True if network is available and connected, false otherwise
     */
    @RequiresPermission(Manifest.permission.ACCESS_NETWORK_STATE)
    private boolean isNetworkAvailable() {
        try {
            ConnectivityManager connectivityManager = (ConnectivityManager) getSystemService(
                    Context.CONNECTIVITY_SERVICE);
            if (connectivityManager == null) {
                return false;
            }

            NetworkInfo activeNetworkInfo = connectivityManager.getActiveNetworkInfo();
            return activeNetworkInfo != null && activeNetworkInfo.isConnected();
        } catch (Exception e) {
            Log.e(TAG, "Error checking network availability", e);
            return false;
        }
    }

    /**
     * Schedules automatic reconnection or prompts user to reconnect manually.
     * Updates connection status to inform user that manual reconnection is needed.
     */
    private void scheduleReconnection() {
        if (reconnectionRunnable != null) {
            reconnectionHandler.removeCallbacks(reconnectionRunnable);
        }

        updateConnectionStatus("Connection lost. Tap refresh to reconnect.", false);
        Log.d(TAG, "Connection lost - user action required to reconnect");
    }

    /**
     * MQTT callback handler for connection events and incoming messages.
     * Handles connection loss, message arrival, and delivery confirmation.
     */
    private MqttCallback mqttCallback = new MqttCallback() {
        @Override
        public void connectionLost(Throwable cause) {
            mainHandler.post(() -> {
                isConnected = false;
                updateConnectionStatus("Connection lost", false);
                Log.w(TAG, "Connection lost", cause);
                scheduleReconnection();
            });
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) throws Exception {
            String payload = new String(message.getPayload());
            Log.d(TAG, "Message received - Topic: " + topic + ", Payload: " + payload);

            mainHandler.post(() -> {
                boolean isOn = COMMAND_ON.equals(payload);
                updateDeviceStatus(topic, isOn);
            });
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
            Log.d(TAG, "Message delivery complete");
        }
    };

    /**
     * Displays a toast message to the user.
     *
     * @param message The message to display
     */
    private void showToast(String message) {
        runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }

    /**
     * Displays a snackbar message to the user.
     *
     * @param message The message to display
     */
    private void showSnackbar(String message) {
        runOnUiThread(() -> {
            View rootView = findViewById(android.R.id.content);
            Snackbar.make(rootView, message, Snackbar.LENGTH_LONG).show();
        });
    }

    /**
     * Called when the activity becomes visible to the user.
     * Does not automatically connect to avoid background service restrictions.
     */
    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "Activity resumed");
    }

    /**
     * Called when the activity is going into the background.
     * Maintains connection to preserve real-time updates.
     */
    @Override
    protected void onPause() {
        super.onPause();
    }

    /**
     * Called when the activity is being destroyed.
     * Cleans up all resources including MQTT client, voice control, and services.
     */
    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (reconnectionRunnable != null) {
            reconnectionHandler.removeCallbacks(reconnectionRunnable);
        }

        if (mqttClient != null && isConnected) {
            try {
                mqttClient.disconnect();
                Log.d(TAG, "Disconnected from MQTT broker");
            } catch (MqttException e) {
                Log.e(TAG, "Error disconnecting", e);
            }
        }
        
        stopVoiceControl();
        if (audioPlayer != null) {
            audioPlayer.release();
        }
        
        stopSpeechRecognitionService();
        
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }
    }
    
    /**
     * Initializes voice control components including Live API client,
     * audio recorder, and audio player.
     */
    private void initializeVoiceControl() {
        liveAPIClient = new LiveAPIClient(new LiveAPIClient.LiveAPIListener() {
            @Override
            public void onConnected() {
                mainHandler.post(() -> {
                    voiceStatus.setText("Connected to Marvin - Say: 'Hey Marvin, turn on the light'");
                    startVoiceButton.setText("Stop Voice");
                    isVoiceActive = true;
                    startWebsocketTimeout();
                });
            }
            
            @Override
            public void onDisconnected() {
                mainHandler.post(() -> {
                    cancelWebsocketTimeout();
                    
                    if (audioRecorder != null) {
                        audioRecorder.stop();
                    }
                    
                    voiceStatus.setText("Disconnected from Marvin. Speech recognition still listening for 'Marvin'...");
                    startVoiceButton.setText("Start Voice");
                    isVoiceActive = false;
                    
                    if (speechRecognitionStatus != null && isSpeechRecognitionRunning) {
                        speechRecognitionStatus.setText("Listening for 'Marvin'...");
                    }
                });
            }
            
            @Override
            public void onError(String error) {
                mainHandler.post(() -> {
                    voiceStatus.setText("Error: " + error);
                    showSnackbar("Voice control error: " + error);
                });
            }
            
            @Override
            public void onAudioReceived(byte[] audioData) {
                if (audioPlayer != null) {
                    audioPlayer.play(audioData);
                }
            }
            
            @Override
            public void onToolCall(String action) {
                Log.d(TAG, "onToolCall called with action: " + action);
                mainHandler.post(() -> {
                    Log.d(TAG, "Voice command detected in MainActivity: " + action);
                    
                    if (audioRecorder != null) {
                        audioRecorder.pauseSending();
                    }
                    
                    boolean turnOn = action.equals("on");
                    Log.d(TAG, "Turn on: " + turnOn);
                    
                    Log.d(TAG, "Updating UI light status...");
                    updateDeviceStatus(LIGHT_TOPIC, turnOn);
                    
                    String command = turnOn ? COMMAND_ON : COMMAND_OFF;
                    Log.d(TAG, "Publishing MQTT message: " + command + " to " + LIGHT_TOPIC);
                    publishMessage(LIGHT_TOPIC, command);
                    
                    String message = "Marvin: Light turned " + (turnOn ? "ON" : "OFF");
                    voiceStatus.setText(message);
                    showToast(message);
                    Log.d(TAG, "All actions completed for command: " + action);
                    
                    mainHandler.postDelayed(() -> {
                        if (audioRecorder != null) {
                            audioRecorder.resumeSending();
                            voiceStatus.setText("Listening... Say: 'Hey Marvin, turn on/off the light'");
                        }
                    }, 3000);
                });
            }
            
            @Override
            public void onTextReceived(String text) {
                mainHandler.post(() -> {
                    Log.d(TAG, "Marvin says: " + text);
                });
            }
        });
        
        audioPlayer = new AudioPlayer();
        
        audioRecorder = new AudioRecorder(new AudioRecorder.AudioDataCallback() {
            @Override
            public void onAudioData(String base64Audio) {
                Log.d(TAG, "Audio data callback received, base64 length: " + base64Audio.length());
                if (liveAPIClient != null && liveAPIClient.isConnected()) {
                    Log.d(TAG, "Sending audio chunk to Live API...");
                    liveAPIClient.sendAudioChunk(base64Audio);
                } else {
                    Log.w(TAG, "Cannot send audio: liveAPIClient=" + (liveAPIClient != null) + ", connected=" + (liveAPIClient != null && liveAPIClient.isConnected()));
                }
            }
        });
    }
    
    /**
     * Starts voice control by connecting to Live API and starting audio recording.
     * Checks for microphone permission before starting.
     */
    private void startVoiceControl() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST_RECORD_AUDIO);
                return;
            }
        }
        
        voiceStatus.setText("Connecting to Marvin...");
        startVoiceButton.setEnabled(false);
        
        if (liveAPIClient != null) {
            liveAPIClient.connect();
        }
        
        mainHandler.postDelayed(() -> {
            if (audioRecorder != null && !audioRecorder.isRecording()) {
                Log.d(TAG, "Starting audio recorder...");
                audioRecorder.start();
                startVoiceButton.setEnabled(true);
                voiceStatus.setText("Recording... Say: 'Hey Marvin, turn on the light'");
            } else {
                Log.w(TAG, "Audio recorder is null or already recording");
            }
        }, 2000);
    }
    
    /**
     * Stops voice control and disconnects from Live API.
     * Cancels timeout timer and stops audio recording.
     */
    private void stopVoiceControl() {
        cancelWebsocketTimeout();
        
        if (audioRecorder != null) {
            audioRecorder.stop();
        }
        
        if (liveAPIClient != null) {
            liveAPIClient.disconnect();
        }
        
        isVoiceActive = false;
        if (startVoiceButton != null) {
            startVoiceButton.setText("Start Voice");
            startVoiceButton.setEnabled(true);
        }
        if (voiceStatus != null) {
            voiceStatus.setText("Tap Start Voice to talk to Marvin");
        }
    }
    
    /**
     * Initializes speech recognition service callbacks.
     * Sets up callbacks for Marvin detection and MQTT command handling.
     */
    private void initializeSpeechRecognitionService() {
        AudioService.setMarvinCallback(() -> {
            Log.d(TAG, "'Marvin' detected! (UI update)");
            mainHandler.post(() -> {
                if (speechRecognitionStatus != null) {
                    speechRecognitionStatus.setText("Marvin detected! Playing response...");
                }
            });
        });
        
        AudioService.setMQTTCallback(new AudioService.MQTTCommandCallback() {
            @Override
            public void onMQTTCommand(String topic, String command) {
                mainHandler.post(() -> {
                    Log.d(TAG, "MQTT command from service: " + command + " to " + topic);
                    boolean turnOn = command.equals(COMMAND_ON);
                    updateDeviceStatus(topic, turnOn);
                    publishMessage(topic, command);
                });
            }
            
            @Override
            public void connectMQTTIfNeeded() {
                mainHandler.post(() -> {
                    if (!isConnected && !isConnecting) {
                        Log.d(TAG, "MQTT not connected, reconnecting from service...");
                        connectToBroker();
                    }
                });
            }
        });
        
        websocketTimeoutRunnable = new Runnable() {
            @Override
            public void run() {
                Log.d(TAG, "15-second timeout reached. Closing websocket...");
                if (liveAPIClient != null && liveAPIClient.isConnected()) {
                    liveAPIClient.disconnect();
                }
                if (audioRecorder != null) {
                    audioRecorder.stop();
                }
                isVoiceActive = false;
                if (startVoiceButton != null) {
                    startVoiceButton.setText("Start Voice");
                    startVoiceButton.setEnabled(true);
                }
                if (voiceStatus != null) {
                    voiceStatus.setText("Disconnected. Speech recognition still listening for 'Marvin'...");
                }
                if (speechRecognitionStatus != null && isSpeechRecognitionRunning) {
                    speechRecognitionStatus.setText("Listening for 'Marvin'...");
                }
                showSnackbar("15-second timeout - Gemini Live disconnected");
            }
        };
        
        audioServiceIntent = new Intent(this, AudioService.class);
    }
    
    /**
     * Initializes TextToSpeech engine for voice responses.
     * Configures TTS with male voice settings and utterance progress listener.
     */
    private void initializeTextToSpeech() {
        textToSpeech = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = textToSpeech.setLanguage(java.util.Locale.getDefault());
                
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.e(TAG, "TTS Language not supported");
                    isTTSReady = false;
                } else {
                    isTTSReady = true;
                    Log.d(TAG, "TTS initialized successfully");
                    
                    try {
                        textToSpeech.setSpeechRate(1.0f);
                        textToSpeech.setPitch(0.8f);
                        Log.d(TAG, "TTS configured with male voice settings");
                    } catch (Exception e) {
                        Log.w(TAG, "Could not set TTS voice parameters", e);
                    }
                    
                    textToSpeech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override
                        public void onStart(String utteranceId) {
                            Log.d(TAG, "TTS started: " + utteranceId);
                        }
                        
                        @Override
                        public void onDone(String utteranceId) {
                            Log.d(TAG, "TTS finished: " + utteranceId);
                            if (utteranceId.equals("marvin_response")) {
                                mainHandler.post(() -> {
                                    isWaitingForTTS = false;
                                    if (speechRecognitionStatus != null) {
                                        speechRecognitionStatus.setText("Opening Gemini Live...");
                                    }
                                    if (!isVoiceActive) {
                                        startVoiceControl();
                                    }
                                });
                            }
                        }
                        
                        @Override
                        public void onError(String utteranceId) {
                            Log.e(TAG, "TTS error: " + utteranceId);
                            isWaitingForTTS = false;
                            mainHandler.post(() -> {
                                if (!isVoiceActive) {
                                    startVoiceControl();
                                }
                            });
                        }
                    });
                }
            } else {
                Log.e(TAG, "TTS initialization failed");
                isTTSReady = false;
            }
        });
    }
    
    /**
     * Plays voice response when "marvin" wake word is detected.
     * Checks MQTT connection and prevents duplicate activations.
     */
    private void playMarvinResponse() {
        if (!isConnected && !isConnecting) {
            Log.d(TAG, "MQTT not connected, attempting to reconnect...");
            connectToBroker();
        } else if (!isConnected) {
            Log.d(TAG, "MQTT connection in progress...");
        }
        
        if (isVoiceActive || isWaitingForTTS) {
            Log.d(TAG, "Voice already active or TTS in progress, ignoring marvin detection");
            return;
        }
        
        if (!isTTSReady || textToSpeech == null) {
            Log.w(TAG, "TTS not ready, starting Gemini Live API directly");
            if (!isVoiceActive) {
                startVoiceControl();
            }
            return;
        }
        
        isWaitingForTTS = true;
        String response = "I am listening";
        
        Bundle params = new Bundle();
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "marvin_response");
        
        int result = textToSpeech.speak(response, TextToSpeech.QUEUE_FLUSH, params, "marvin_response");
        
        if (result == TextToSpeech.ERROR) {
            Log.e(TAG, "Error speaking TTS");
            isWaitingForTTS = false;
            if (!isVoiceActive) {
                startVoiceControl();
            }
        } else {
            Log.d(TAG, "Playing TTS response: " + response);
        }
    }
    
    /**
     * Starts the 15-second timeout timer for websocket closure.
     * Cancels any existing timeout before starting a new one.
     */
    private void startWebsocketTimeout() {
        cancelWebsocketTimeout();
        websocketTimeoutHandler.postDelayed(websocketTimeoutRunnable, WEBSOCKET_TIMEOUT_MS);
        Log.d(TAG, "Started 15-second websocket timeout timer");
    }
    
    /**
     * Cancels the websocket timeout timer.
     */
    private void cancelWebsocketTimeout() {
        websocketTimeoutHandler.removeCallbacks(websocketTimeoutRunnable);
    }
    
    /**
     * Starts the speech recognition service as a foreground service.
     * Checks for microphone permission before starting.
     */
    private void startSpeechRecognitionService() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST_RECORD_AUDIO);
                return;
            }
        }
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(audioServiceIntent);
            } else {
                startService(audioServiceIntent);
            }
            isSpeechRecognitionRunning = true;
            
            if (startSpeechRecognitionButton != null) {
                startSpeechRecognitionButton.setText("Stop Listening");
            }
            if (speechRecognitionStatus != null) {
                speechRecognitionStatus.setText("Listening for 'Marvin'...");
            }
            
            Log.d(TAG, "Speech recognition service started as foreground service");
            showSnackbar("Speech recognition started - listening for 'Marvin' (works in background)");
        } catch (Exception e) {
            Log.e(TAG, "Failed to start speech recognition service", e);
            showSnackbar("Error starting speech recognition: " + e.getMessage());
        }
    }
    
    /**
     * Stops the speech recognition service.
     * Updates UI to reflect the stopped state.
     */
    private void stopSpeechRecognitionService() {
        try {
            if (audioServiceIntent != null) {
                stopService(audioServiceIntent);
            }
            
            isSpeechRecognitionRunning = false;
            
            if (startSpeechRecognitionButton != null) {
                startSpeechRecognitionButton.setText("Start Listening");
            }
            if (speechRecognitionStatus != null) {
                speechRecognitionStatus.setText("Speech recognition stopped");
            }
            
            Log.d(TAG, "Speech recognition service stopped");
            showSnackbar("Speech recognition stopped");
        } catch (Exception e) {
            Log.e(TAG, "Failed to stop speech recognition service", e);
            showSnackbar("Error stopping speech recognition: " + e.getMessage());
        }
    }
    
    /**
     * Handles permission request results.
     * Starts the appropriate service based on which permission was requested.
     *
     * @param requestCode The request code passed to requestPermissions()
     * @param permissions The requested permissions
     * @param grantResults The grant results for the corresponding permissions
     */
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        
        if (requestCode == PERMISSION_REQUEST_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (!isSpeechRecognitionRunning) {
                    startSpeechRecognitionService();
                } else if (!isVoiceActive) {
                    startVoiceControl();
                }
            } else {
                showSnackbar("Microphone permission is required");
                if (speechRecognitionStatus != null) {
                    speechRecognitionStatus.setText("Microphone permission denied");
                }
                if (voiceStatus != null) {
                    voiceStatus.setText("Microphone permission denied");
                }
            }
        }
    }
}
