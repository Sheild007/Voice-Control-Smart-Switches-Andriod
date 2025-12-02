package com.example.smartswicthes;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
 * - Error handling and user feedback
 */
public class MainActivity extends AppCompatActivity {

    private static final String TAG = "SmartHomeController";

    // MQTT Configuration
    private static final String MQTT_BROKER_URL = "tcp://broker.hivemq.com:1883";
    private static final String CLIENT_ID = "SmartHomeApp_" + System.currentTimeMillis();
    private static final String LIGHT_TOPIC = "home/light";
    private static final String FAN_TOPIC = "home/fan";
    private static final String COMMAND_ON = "turn_on";
    private static final String COMMAND_OFF = "turn_off";

    // MQTT Client - Using pure Java client instead of Android service
    private MqttClient mqttClient;
    private boolean isConnected = false;
    private boolean isConnecting = false;

    // UI Components
    private SwitchMaterial lightSwitch;
    private SwitchMaterial fanSwitch;
    private TextView lightStatus;
    private TextView fanStatus;
    private TextView connectionStatus;
    private View connectionIndicator;
    private ImageView refreshButton;
    private ProgressBar loadingProgress;
    private ImageView lightIcon;
    private ImageView fanIcon;
    private MaterialButton startVoiceButton;
    private TextView voiceStatus;
    
    // Voice Control Components
    private LiveAPIClient liveAPIClient;
    private AudioRecorder audioRecorder;
    private AudioPlayer audioPlayer;
    private boolean isVoiceActive = false;
    
    // Permission request code
    private static final int PERMISSION_REQUEST_RECORD_AUDIO = 100;

    // Device States
    private boolean lightState = false;
    private boolean fanState = false;

    // Handlers for UI updates
    private Handler mainHandler = new Handler(Looper.getMainLooper());

    // Reconnection variables
    private Handler reconnectionHandler = new Handler(Looper.getMainLooper());
    private Runnable reconnectionRunnable;
    private static final int RECONNECTION_DELAY = 5000; // 5 seconds

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            setContentView(R.layout.activity_main);

            initializeViews();
            setupClickListeners();
            initializeMqttClient();
            initializeVoiceControl();

            // Don't automatically connect MQTT to avoid background service restrictions
            // User can connect manually using the refresh button
            updateConnectionStatus("Tap refresh to connect", false);
            Log.d(TAG, "MainActivity initialized successfully");

        } catch (Exception e) {
            Log.e(TAG, "Error in onCreate", e);
            // Show basic error message
            Toast.makeText(this, "Error initializing app: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Initialize all UI components and set up references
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

            // Check for null views
            if (lightSwitch == null || fanSwitch == null || lightStatus == null ||
                    fanStatus == null || connectionStatus == null || connectionIndicator == null) {
                throw new RuntimeException("One or more required views not found in layout");
            }

            // Set initial states safely with delay to ensure views are fully ready
            runOnUiThread(() -> {
                // Set initial text and switch states without background updates initially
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

                // Update device status with background colors after a small delay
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
     * Set up click listeners for interactive UI components
     */
    private void setupClickListeners() {
        try {
            // Light switch listener
            if (lightSwitch != null) {
                lightSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (buttonView.isPressed()) { // Only respond to user interactions
                        controlDevice(LIGHT_TOPIC, isChecked);
                    }
                });
            }

            // Fan switch listener
            if (fanSwitch != null) {
                fanSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (buttonView.isPressed()) { // Only respond to user interactions
                        controlDevice(FAN_TOPIC, isChecked);
                    }
                });
            }

            // Refresh button listener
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
            
            // Start Voice button listener
            if (startVoiceButton != null) {
                startVoiceButton.setOnClickListener(v -> {
                    if (!isVoiceActive) {
                        startVoiceControl();
                    } else {
                        stopVoiceControl();
                    }
                });
            }

            Log.d(TAG, "Click listeners set up successfully");
        } catch (Exception e) {
            Log.e(TAG, "Error setting up click listeners", e);
        }
    }

    /**
     * Initialize MQTT client with proper configuration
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
     * Connect to MQTT broker with proper error handling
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

        // Use background thread for synchronous MQTT connection
        new Thread(() -> {
            try {
                MqttConnectOptions options = new MqttConnectOptions();
                options.setAutomaticReconnect(true);
                options.setCleanSession(false);
                options.setConnectionTimeout(10);
                options.setKeepAliveInterval(20);

                // Synchronous connection
                mqttClient.connect(options);

                // Connection successful
                mainHandler.post(() -> {
                    isConnecting = false;
                    isConnected = true;
                    showLoadingIndicator(false);
                    updateConnectionStatus("Connected to broker", true);

                    // Subscribe to device topics
                    subscribeToTopics();

                    showSnackbar("Successfully connected to MQTT broker!");
                    Log.d(TAG, "Connected to MQTT broker successfully");
                });

            } catch (MqttException e) {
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
                        } else {
                            errorMsg = "Connection failed: " + exceptionMsg;
                        }
                    }

                    showSnackbar(errorMsg);
                    Log.e(TAG, "Connection failed", e);
                    scheduleReconnection();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    isConnecting = false;
                    showLoadingIndicator(false);
                    updateConnectionStatus("Unexpected error", false);
                    showSnackbar("Unexpected error: " + e.getMessage());
                    Log.e(TAG, "Unexpected exception", e);
                });
            }
        }).start();
    }

    /**
     * Subscribe to device topics for real-time updates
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
     * Control a specific device by publishing MQTT message
     */
    private void controlDevice(String topic, boolean turnOn) {
        if (!isConnected) {
            showSnackbar("Not connected to broker");
            // Revert switch state
            mainHandler.post(() -> updateSwitchState(topic, !turnOn));
            return;
        }

        String command = turnOn ? COMMAND_ON : COMMAND_OFF;
        publishMessage(topic, command);
    }

    /**
     * Publish MQTT message to control devices
     */
    private void publishMessage(String topic, String message) {
        try {
            MqttMessage mqttMessage = new MqttMessage();
            mqttMessage.setPayload(message.getBytes());
            mqttMessage.setQos(1);
            mqttMessage.setRetained(false);

            mqttClient.publish(topic, mqttMessage);

            Log.d(TAG, "Published: " + message + " to " + topic);

            // Provide immediate feedback
            String deviceName = topic.equals(LIGHT_TOPIC) ? "home/light" : "Fan";
            String action = message.equals(COMMAND_ON) ? "turned on" : "turned off";
            showToast(deviceName + " " + action);

        } catch (MqttException e) {
            Log.e(TAG, "Failed to publish message", e);
            showSnackbar("Failed to send command");

            // Revert switch state on failure
            boolean revertState = !message.equals(COMMAND_ON);
            mainHandler.post(() -> updateSwitchState(topic, revertState));
        }
    }

    /**
     * Update device status in UI
     */
    private void updateDeviceStatus(String topic, boolean isOn) {
        runOnUiThread(() -> {
            try {
                if (topic.equals(LIGHT_TOPIC)) {
                    lightState = isOn;
                    if (lightStatus != null) {
                        lightStatus.setText(isOn ? "ON" : "OFF");
                        lightStatus.setTextColor(ContextCompat.getColor(this,
                                isOn ? R.color.status_on : R.color.status_off));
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
                        fanStatus.setTextColor(ContextCompat.getColor(this,
                                isOn ? R.color.status_on : R.color.status_off));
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
     * Update switch state without triggering listeners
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

            // Restore listener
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
     * Update status text background color
     */
    private void updateStatusBackground(TextView statusView, boolean isOn) {
        try {
            if (statusView != null) {
                // Get the background drawable
                android.graphics.drawable.Drawable background = statusView.getBackground();

                // Check if it's a GradientDrawable
                if (background instanceof GradientDrawable) {
                    GradientDrawable gradientBackground = (GradientDrawable) background;
                    int color = ContextCompat.getColor(this, isOn ? R.color.status_on : R.color.status_off);
                    gradientBackground.setColor(color);
                } else {
                    // If background is not GradientDrawable, set a simple color background
                    int color = ContextCompat.getColor(this, isOn ? R.color.status_on : R.color.status_off);
                    statusView.setBackgroundColor(color);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error updating status background", e);
        }
    }

    /**
     * Update icon tint based on device state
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
     * Update connection status indicator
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

                    // Get the background drawable
                    android.graphics.drawable.Drawable background = connectionIndicator.getBackground();

                    if (background instanceof GradientDrawable) {
                        GradientDrawable gradientBackground = (GradientDrawable) background;
                        gradientBackground.setColor(ContextCompat.getColor(this, indicatorColor));
                    } else {
                        // If background is not GradientDrawable, set a simple color background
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
     * Show/hide loading indicator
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
     * Animate refresh button rotation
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
     * Check if network is available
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
     * Schedule automatic reconnection
     */
    private void scheduleReconnection() {
        if (reconnectionRunnable != null) {
            reconnectionHandler.removeCallbacks(reconnectionRunnable);
        }

        // Instead of automatic reconnection, just update status to prompt user action
        // This avoids background service restrictions
        updateConnectionStatus("Connection lost. Tap refresh to reconnect.", false);
        Log.d(TAG, "Connection lost - user action required to reconnect");

        // Optional: uncomment below for automatic reconnection attempts (may cause
        // background service issues)
        /*
         * reconnectionRunnable = () -> {
         * updateConnectionStatus("Reconnecting...", false);
         * connectToBroker();
         * };
         * reconnectionHandler.postDelayed(reconnectionRunnable, RECONNECTION_DELAY);
         */
    }

    /**
     * MQTT callback for handling incoming messages and connection events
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
     * Show toast message
     */
    private void showToast(String message) {
        runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }

    /**
     * Show snackbar message
     */
    private void showSnackbar(String message) {
        runOnUiThread(() -> {
            View rootView = findViewById(android.R.id.content);
            Snackbar.make(rootView, message, Snackbar.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Don't automatically connect on resume to avoid background service issues
        // User can manually connect using the refresh button if needed
        Log.d(TAG, "Activity resumed");
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Don't disconnect on pause to maintain real-time updates
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        // Clean up reconnection handler
        if (reconnectionRunnable != null) {
            reconnectionHandler.removeCallbacks(reconnectionRunnable);
        }

        // Disconnect MQTT client
        if (mqttClient != null && isConnected) {
            try {
                mqttClient.disconnect();
                Log.d(TAG, "Disconnected from MQTT broker");
            } catch (MqttException e) {
                Log.e(TAG, "Error disconnecting", e);
            }
        }
        
        // Clean up voice control
        stopVoiceControl();
        if (audioPlayer != null) {
            audioPlayer.release();
        }
    }
    
    /**
     * Initialize voice control components
     */
    private void initializeVoiceControl() {
        // Initialize Live API client
        liveAPIClient = new LiveAPIClient(new LiveAPIClient.LiveAPIListener() {
            @Override
            public void onConnected() {
                mainHandler.post(() -> {
                    voiceStatus.setText("Connected to Marvin - Say: 'Hey Marvin, turn on the light'");
                    startVoiceButton.setText("Stop Voice");
                    isVoiceActive = true;
                });
            }
            
            @Override
            public void onDisconnected() {
                mainHandler.post(() -> {
                    voiceStatus.setText("Disconnected from Marvin");
                    startVoiceButton.setText("Start Voice");
                    isVoiceActive = false;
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
                // Play Marvin's audio response
                if (audioPlayer != null) {
                    audioPlayer.play(audioData);
                }
            }
            
            @Override
            public void onToolCall(String action) {
                // Command detected! Toggle UI and send MQTT
                Log.d(TAG, "🎯 onToolCall called with action: " + action);
                mainHandler.post(() -> {
                    Log.d(TAG, "✅✅✅ Voice command detected in MainActivity: " + action);
                    
                    // Pause audio sending to prevent re-processing
                    if (audioRecorder != null) {
                        audioRecorder.pauseSending();
                    }
                    
                    boolean turnOn = action.equals("on");
                    Log.d(TAG, "Turn on: " + turnOn);
                    
                    // 1. Update UI light
                    Log.d(TAG, "Updating UI light status...");
                    updateDeviceStatus(LIGHT_TOPIC, turnOn);
                    
                    // 2. Send MQTT command
                    String command = turnOn ? COMMAND_ON : COMMAND_OFF;
                    Log.d(TAG, "Publishing MQTT message: " + command + " to " + LIGHT_TOPIC);
                    publishMessage(LIGHT_TOPIC, command);
                    
                    // Show feedback
                    String message = "Marvin: Light turned " + (turnOn ? "ON" : "OFF");
                    voiceStatus.setText(message);
                    showToast(message);
                    Log.d(TAG, "✅ All actions completed for command: " + action);
                    
                    // Resume audio sending after 3 seconds to allow for next command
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
                    // Optionally show text in UI
                });
            }
        });
        
        // Initialize audio player
        audioPlayer = new AudioPlayer();
        
        // Initialize audio recorder (will start when voice control starts)
        audioRecorder = new AudioRecorder(new AudioRecorder.AudioDataCallback() {
            @Override
            public void onAudioData(String base64Audio) {
                // Send audio chunk to Live API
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
     * Start voice control - connect to Live API and start recording
     */
    private void startVoiceControl() {
        // Check for audio permission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST_RECORD_AUDIO);
                return;
            }
        }
        
        voiceStatus.setText("Connecting to Marvin...");
        startVoiceButton.setEnabled(false);
        
        // Connect to Live API
        if (liveAPIClient != null) {
            liveAPIClient.connect();
        }
        
        // Start audio recording after a short delay (to allow connection)
        mainHandler.postDelayed(() -> {
            if (audioRecorder != null && !audioRecorder.isRecording()) {
                Log.d(TAG, "Starting audio recorder...");
                audioRecorder.start();
                startVoiceButton.setEnabled(true);
                voiceStatus.setText("Recording... Say: 'Hey Marvin, turn on the light'");
            } else {
                Log.w(TAG, "Audio recorder is null or already recording");
            }
        }, 2000); // Increased delay to ensure connection is established
    }
    
    /**
     * Stop voice control
     */
    private void stopVoiceControl() {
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
    
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        
        if (requestCode == PERMISSION_REQUEST_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                // Permission granted, start voice control
                startVoiceControl();
            } else {
                // Permission denied
                showSnackbar("Microphone permission is required for voice control");
                voiceStatus.setText("Microphone permission denied");
            }
        }
    }
}