package com.example.smartswicthes;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Foreground Service for Continuous Speech Recognition and Voice Control
 * 
 * Listens continuously for the wake word "marvin" to trigger Gemini Live API.
 * Works independently even when app is minimized or closed, running as a
 * foreground service to comply with Android background restrictions.
 * 
 * Features:
 * - Continuous speech recognition for wake word detection
 * - Automatic Gemini Live API connection on wake word
 * - MQTT command execution via callbacks
 * - Text-to-speech responses
 * - 15-second timeout for websocket connections
 */
public class AudioService extends Service {
    private static final String TAG = "AudioService";
    private static final String CHANNEL_ID = "MarvinVoiceServiceChannel";
    private static final int NOTIFICATION_ID = 1;
    private static final long WEBSOCKET_TIMEOUT_MS = 15000;
    
    private SpeechRecognizer speechRecognizer;
    private Intent speechIntent;
    private boolean isListening = false;
    private Handler mainHandler;
    private Handler websocketTimeoutHandler;
    private Runnable websocketTimeoutRunnable;
    
    private LiveAPIClient liveAPIClient;
    private AudioRecorder audioRecorder;
    private AudioPlayer audioPlayer;
    private TextToSpeech textToSpeech;
    private boolean isTTSReady = false;
    private boolean isVoiceActive = false;
    private boolean isWaitingForTTS = false;
    private boolean isDisconnecting = false;
    
    /**
     * Callback interface for Marvin wake word detection
     */
    public interface MarvinDetectionCallback {
        /**
         * Called when "marvin" wake word is detected
         */
        void onMarvinDetected();
    }
    
    /**
     * Callback interface for MQTT command execution
     */
    public interface MQTTCommandCallback {
        /**
         * Called when a device command should be executed
         * @param topic MQTT topic (e.g., "home/light")
         * @param command Command to execute ("turn_on" or "turn_off")
         */
        void onMQTTCommand(String topic, String command);
        
        /**
         * Called to ensure MQTT connection is established
         */
        void connectMQTTIfNeeded();
    }
    
    private static MarvinDetectionCallback marvinCallback;
    private static MQTTCommandCallback mqttCallback;
    
    /**
     * Sets the callback for Marvin detection events
     * @param cb Callback instance
     */
    public static void setMarvinCallback(MarvinDetectionCallback cb) {
        marvinCallback = cb;
    }
    
    /**
     * Sets the callback for MQTT command execution
     * @param cb Callback instance
     */
    public static void setMQTTCallback(MQTTCommandCallback cb) {
        mqttCallback = cb;
    }
    
    private final IBinder binder = new LocalBinder();
    
    /**
     * Binder class for service binding
     */
    public class LocalBinder extends Binder {
        /**
         * Returns the AudioService instance
         * @return AudioService instance
         */
        AudioService getService() {
            return AudioService.this;
        }
    }
    
    /**
     * Called when service is created
     * Initializes all components and sets up notification channel
     */
    @Override
    public void onCreate() {
        super.onCreate();
        mainHandler = new Handler(Looper.getMainLooper());
        websocketTimeoutHandler = new Handler(Looper.getMainLooper());
        createNotificationChannel();
        initializeVoiceControl();
        initializeTextToSpeech();
        initializeWebsocketTimeout();
        Log.d(TAG, "AudioService created");
    }
    
    /**
     * Initializes the websocket timeout runnable
     * Closes websocket connection after 15 seconds to save resources
     */
    private void initializeWebsocketTimeout() {
        websocketTimeoutRunnable = new Runnable() {
            @Override
            public void run() {
                Log.d(TAG, "15-second timeout reached. Closing websocket...");
                mainHandler.post(() -> {
                    if (liveAPIClient != null) {
                        boolean wasConnected = liveAPIClient.isConnected();
                        Log.d(TAG, "Websocket connected status before disconnect: " + wasConnected);
                        if (wasConnected && !isDisconnecting) {
                            Log.d(TAG, "Calling disconnect() due to timeout");
                            liveAPIClient.disconnect();
                        } else {
                            if (isDisconnecting) {
                                Log.d(TAG, "Already disconnecting, skipping timeout action");
                            } else {
                                Log.w(TAG, "Websocket was not connected, skipping disconnect");
                            }
                        }
                    } else {
                        Log.w(TAG, "LiveAPIClient is null, cannot disconnect");
                    }
                });
            }
        };
    }
    
    /**
     * Called when service is started
     * Starts foreground service and initializes speech recognition
     * @param intent Intent that started the service
     * @param flags Additional flags
     * @param startId Unique start ID
     * @return Service start mode (START_STICKY)
     */
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "Service Starting as Foreground Service...");
        startForeground(NOTIFICATION_ID, createNotification());
        mainHandler.post(this::initSpeechRecognizer);
        return START_STICKY;
    }
    
    /**
     * Creates notification channel for Android 8.0+
     */
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Marvin Voice Service",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Continuous listening for 'Marvin' wake word");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }
    
    /**
     * Creates persistent notification for foreground service
     * @return Notification instance
     */
    private Notification createNotification() {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, notificationIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );
        
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Marvin Voice Service")
                .setContentText("Listening for 'Marvin'...")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
    }
    
    /**
     * Updates the foreground service notification text
     * @param text New notification text
     */
    private void updateNotification(String text) {
        NotificationManager manager = (NotificationManager) getSystemService(NotificationManager.class);
        if (manager != null) {
            Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setContentTitle("Marvin Voice Service")
                    .setContentText(text)
                    .setSmallIcon(android.R.drawable.ic_media_play)
                    .setOngoing(true)
                    .build();
            manager.notify(NOTIFICATION_ID, notification);
        }
    }
    
    /**
     * Initializes voice control components
     * Sets up Live API client, audio recorder, and audio player
     */
    private void initializeVoiceControl() {
        liveAPIClient = new LiveAPIClient(new LiveAPIClient.LiveAPIListener() {
            @Override
            public void onConnected() {
                mainHandler.post(() -> {
                    updateNotification("Connected to Marvin - Ready for commands");
                    isVoiceActive = true;
                    startAudioRecording();
                    startWebsocketTimeout();
                });
            }
            
            @Override
            public void onDisconnected() {
                mainHandler.post(() -> {
                    if (isDisconnecting) {
                        Log.d(TAG, "Already handling disconnect, skipping duplicate");
                        return;
                    }
                    
                    isDisconnecting = true;
                    
                    cancelWebsocketTimeout();
                    
                    if (audioRecorder != null) {
                        audioRecorder.stop();
                    }
                    
                    isWaitingForTTS = false;
                    
                    playGoodbyeMessage();
                    
                    updateNotification("Listening for 'Marvin'...");
                    isVoiceActive = false;
                    
                    Log.d(TAG, "onDisconnected: isListening=" + isListening + ", speechRecognizer=" + (speechRecognizer != null));
                    if (speechRecognizer != null) {
                        if (isListening) {
                            try {
                                speechRecognizer.stopListening();
                                isListening = false;
                            } catch (Exception e) {
                                Log.w(TAG, "Error stopping speech recognition in onDisconnected", e);
                            }
                        }
                        mainHandler.postDelayed(() -> {
                            if (speechRecognizer != null && !isListening) {
                                startListening();
                                Log.d(TAG, "Speech recognition restarted in onDisconnected");
                            }
                        }, 200);
                    } else {
                        Log.w(TAG, "Speech recognizer is null in onDisconnected!");
                    }
                    
                    mainHandler.postDelayed(() -> {
                        isDisconnecting = false;
                    }, 2000);
                });
            }
            
            @Override
            public void onError(String error) {
                mainHandler.post(() -> {
                    updateNotification("Error: " + error);
                    Log.e(TAG, "Live API error: " + error);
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
                mainHandler.post(() -> {
                    Log.d(TAG, "Tool call received: " + action);
                    
                    if (audioRecorder != null) {
                        audioRecorder.pauseSending();
                    }
                    
                    if (mqttCallback != null) {
                        String topic = "home/light";
                        String command = action.equals("on") ? "turn_on" : "turn_off";
                        mqttCallback.onMQTTCommand(topic, command);
                        updateNotification("Marvin: Light turned " + action.toUpperCase());
                    }
                    
                    mainHandler.postDelayed(() -> {
                        if (audioRecorder != null) {
                            audioRecorder.resumeSending();
                        }
                        updateNotification("Listening for commands...");
                    }, 3000);
                });
            }
            
            @Override
            public void onTextReceived(String text) {
                Log.d(TAG, "Marvin says: " + text);
            }
        });
        
        audioRecorder = new AudioRecorder(base64Audio -> {
            if (liveAPIClient != null && isVoiceActive) {
                liveAPIClient.sendAudioChunk(base64Audio);
            }
        });
        
        audioPlayer = new AudioPlayer();
    }
    
    /**
     * Initializes TextToSpeech engine
     * Configures voice settings and utterance progress listener
     */
    private void initializeTextToSpeech() {
        textToSpeech = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = textToSpeech.setLanguage(Locale.getDefault());
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.e(TAG, "TTS Language not supported");
                    isTTSReady = false;
                } else {
                    isTTSReady = true;
                    try {
                        textToSpeech.setSpeechRate(1.0f);
                        textToSpeech.setPitch(0.8f);
                        Log.d(TAG, "TTS initialized with male voice settings");
                    } catch (Exception e) {
                        Log.w(TAG, "Could not set TTS voice parameters", e);
                    }
                }
            } else {
                Log.e(TAG, "TTS initialization failed");
                isTTSReady = false;
            }
        });
    }
    
    /**
     * Starts audio recording after a delay
     * Allows time for websocket connection to establish
     */
    private void startAudioRecording() {
        mainHandler.postDelayed(() -> {
            if (audioRecorder != null && !audioRecorder.isRecording()) {
                audioRecorder.start();
                Log.d(TAG, "Audio recording started");
            }
        }, 2000);
    }
    
    /**
     * Starts the 15-second timeout timer for websocket closure
     * Cancels any existing timeout before starting new one
     */
    private void startWebsocketTimeout() {
        cancelWebsocketTimeout();
        
        if (websocketTimeoutHandler == null) {
            Log.e(TAG, "websocketTimeoutHandler is null! Reinitializing...");
            websocketTimeoutHandler = new Handler(Looper.getMainLooper());
        }
        
        if (websocketTimeoutRunnable == null) {
            Log.e(TAG, "websocketTimeoutRunnable is null! Reinitializing...");
            initializeWebsocketTimeout();
        }
        
        websocketTimeoutHandler.postDelayed(websocketTimeoutRunnable, WEBSOCKET_TIMEOUT_MS);
        Log.d(TAG, "Started 15-second websocket timeout timer (will expire in " + WEBSOCKET_TIMEOUT_MS + "ms)");
    }
    
    /**
     * Cancels the websocket timeout timer
     */
    private void cancelWebsocketTimeout() {
        if (websocketTimeoutHandler != null && websocketTimeoutRunnable != null) {
            websocketTimeoutHandler.removeCallbacks(websocketTimeoutRunnable);
            Log.d(TAG, "Cancelled websocket timeout timer");
        } else {
            Log.w(TAG, "Cannot cancel timeout - handler or runnable is null");
        }
    }
    
    /**
     * Plays "okay bye" message using TTS when websocket closes
     * Ensures speech recognition restarts after message completes
     */
    private void playGoodbyeMessage() {
        if (!isTTSReady || textToSpeech == null) {
            Log.w(TAG, "TTS not ready for goodbye message");
            if (!isListening && speechRecognizer != null) {
                startListening();
            }
            return;
        }
        
        String goodbyeMessage = "okay bye";
        Bundle params = new Bundle();
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "goodbye_message");
        
        textToSpeech.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                Log.d(TAG, "TTS goodbye started: " + utteranceId);
            }
            
            @Override
            public void onDone(String utteranceId) {
                if (utteranceId.equals("goodbye_message")) {
                    Log.d(TAG, "TTS goodbye finished");
                    mainHandler.post(() -> {
                        Log.d(TAG, "Checking speech recognition state: isListening=" + isListening + ", speechRecognizer=" + (speechRecognizer != null));
                        if (speechRecognizer != null) {
                            if (isListening) {
                                Log.d(TAG, "Stopping current speech recognition to restart...");
                                try {
                                    speechRecognizer.stopListening();
                                    isListening = false;
                                } catch (Exception e) {
                                    Log.w(TAG, "Error stopping speech recognition", e);
                                }
                            }
                            mainHandler.postDelayed(() -> {
                                if (speechRecognizer != null && !isListening) {
                                    startListening();
                                    Log.d(TAG, "Speech recognition restarted after goodbye message - ready for 'Marvin' detection");
                                } else {
                                    Log.w(TAG, "Cannot restart speech recognition: isListening=" + isListening + ", speechRecognizer=" + (speechRecognizer != null));
                                }
                            }, 300);
                        } else {
                            Log.e(TAG, "Speech recognizer is null, cannot restart!");
                        }
                        isWaitingForTTS = false;
                    });
                }
            }
            
            @Override
            public void onError(String utteranceId) {
                Log.e(TAG, "TTS goodbye error: " + utteranceId);
                mainHandler.post(() -> {
                    if (!isListening && speechRecognizer != null) {
                        startListening();
                    }
                    isWaitingForTTS = false;
                });
            }
        });
        
        int result = textToSpeech.speak(goodbyeMessage, TextToSpeech.QUEUE_FLUSH, params, "goodbye_message");
        if (result == TextToSpeech.ERROR) {
            Log.e(TAG, "Error speaking goodbye TTS");
            if (!isListening && speechRecognizer != null) {
                startListening();
            }
            isWaitingForTTS = false;
        } else {
            Log.d(TAG, "Playing goodbye message: " + goodbyeMessage);
        }
    }
    
    /**
     * Plays voice response when "marvin" wake word is detected
     * Checks MQTT connection and prevents duplicate activations
     */
    private void playMarvinResponse() {
        if (isVoiceActive) {
            Log.d(TAG, "Voice already active, ignoring marvin detection");
            return;
        }
        
        if (isWaitingForTTS) {
            Log.d(TAG, "TTS in progress, but resetting flag to allow immediate re-detection");
            isWaitingForTTS = false;
        }
        
        if (mqttCallback != null) {
            mqttCallback.connectMQTTIfNeeded();
        }
        
        if (!isTTSReady || textToSpeech == null) {
            Log.w(TAG, "TTS not ready, starting Live API directly");
            startVoiceControl();
            return;
        }
        
        isWaitingForTTS = true;
        String response = "I am listening";
        
        Bundle params = new Bundle();
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "marvin_response");
        
        textToSpeech.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                Log.d(TAG, "TTS started: " + utteranceId);
            }
            
            @Override
            public void onDone(String utteranceId) {
                if (utteranceId.equals("marvin_response")) {
                    mainHandler.post(() -> {
                        isWaitingForTTS = false;
                        updateNotification("Opening Gemini Live...");
                        startVoiceControl();
                    });
                }
            }
            
            @Override
            public void onError(String utteranceId) {
                Log.e(TAG, "TTS error: " + utteranceId);
                isWaitingForTTS = false;
                mainHandler.post(() -> startVoiceControl());
            }
        });
        
        int result = textToSpeech.speak(response, TextToSpeech.QUEUE_FLUSH, params, "marvin_response");
        if (result == TextToSpeech.ERROR) {
            Log.e(TAG, "Error speaking TTS");
            isWaitingForTTS = false;
            startVoiceControl();
        }
    }
    
    /**
     * Starts voice control by connecting to Live API
     */
    private void startVoiceControl() {
        if (liveAPIClient != null) {
            liveAPIClient.connect();
        }
    }
    
    /**
     * Initializes speech recognizer on main thread
     * Sets up recognition listener and starts continuous listening
     */
    private void initSpeechRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new MarvinRecognitionListener());
            
            speechIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
            speechIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            
            startListening();
        } else {
            Log.e(TAG, "Speech Recognition not available on this device!");
        }
    }
    
    /**
     * Starts continuous speech recognition
     * Automatically restarts on errors to maintain continuous listening
     */
    private void startListening() {
        if (!isListening && speechRecognizer != null) {
            try {
                speechRecognizer.startListening(speechIntent);
                isListening = true;
                Log.d(TAG, "Listening for 'Marvin'... (speech recognition active)");
            } catch (Exception e) {
                Log.e(TAG, "Start Error: " + e.getMessage(), e);
                isListening = false;
                mainHandler.postDelayed(() -> {
                    if (!isListening && speechRecognizer != null) {
                        try {
                            speechRecognizer.startListening(speechIntent);
                            isListening = true;
                            Log.d(TAG, "Retry: Listening for 'Marvin'...");
                        } catch (Exception retryException) {
                            Log.e(TAG, "Retry Start Error: " + retryException.getMessage(), retryException);
                        }
                    }
                }, 500);
            }
        } else {
            Log.d(TAG, "startListening() called but skipped: isListening=" + isListening + ", speechRecognizer=" + (speechRecognizer != null));
        }
    }
    
    /**
     * Stops speech recognition
     */
    public void stopListening() {
        if (speechRecognizer != null && isListening) {
            try {
                speechRecognizer.stopListening();
                isListening = false;
                Log.d(TAG, "Stopped listening");
            } catch (Exception e) {
                Log.e(TAG, "Stop Error: " + e.getMessage());
            }
        }
    }
    
    /**
     * Recognition listener implementation for wake word detection
     */
    private class MarvinRecognitionListener implements RecognitionListener {
        @Override
        public void onReadyForSpeech(Bundle params) { }

        @Override
        public void onBeginningOfSpeech() { }

        @Override
        public void onRmsChanged(float rmsdB) { }

        @Override
        public void onBufferReceived(byte[] buffer) { }
        
        @Override
        public void onEndOfSpeech() {
            Log.d(TAG, "Speech Ended");
            isListening = false;
        }
        
        @Override
        public void onError(int error) {
            String errorMessage = getErrorText(error);
            Log.w(TAG, "Speech Error: " + errorMessage);
            isListening = false;
            
            mainHandler.postDelayed(() -> startListening(), 100);
        }
        
        @Override
        public void onResults(Bundle results) {
            processResults(results);
            mainHandler.postDelayed(() -> startListening(), 100);
        }
        
        @Override
        public void onPartialResults(Bundle partialResults) {
            processResults(partialResults);
        }
        
        @Override
        public void onEvent(int eventType, Bundle params) { }
    }
    
    /**
     * Processes speech recognition results
     * Searches for "marvin" wake word and triggers voice control
     * @param bundle Recognition results bundle
     */
    private void processResults(Bundle bundle) {
        ArrayList<String> matches = bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (matches != null) {
            for (String text : matches) {
                String lowerText = text.toLowerCase();
                Log.d(TAG, "Heard: " + lowerText);
                
                if (lowerText.contains("marvin")) {
                    printPriorityMessage();
                    mainHandler.post(() -> {
                        playMarvinResponse();
                    });
                    if (marvinCallback != null) {
                        mainHandler.post(() -> marvinCallback.onMarvinDetected());
                    }
                }
            }
        }
    }
    
    /**
     * Logs priority message when Marvin is detected
     */
    private void printPriorityMessage() {
        Log.e(TAG, "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!");
        Log.e(TAG, "!!! SUCCESS: MARVIN DETECTED !!!");
        Log.e(TAG, "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!");
    }
    
    /**
     * Converts error code to human-readable message
     * @param errorCode Speech recognition error code
     * @return Error message string
     */
    private String getErrorText(int errorCode) {
        switch (errorCode) {
            case SpeechRecognizer.ERROR_AUDIO:
                return "Audio recording error";
            case SpeechRecognizer.ERROR_CLIENT:
                return "Client side error";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "Insufficient permissions";
            case SpeechRecognizer.ERROR_NETWORK:
                return "Network error";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "Network timeout";
            case SpeechRecognizer.ERROR_NO_MATCH:
                return "No match";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "RecognitionService busy";
            case SpeechRecognizer.ERROR_SERVER:
                return "Error from server";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "No speech input";
            default:
                return "Didn't understand, please try again.";
        }
    }
    
    /**
     * Called when service is destroyed
     * Cleans up all resources and clears callbacks
     */
    @Override
    public void onDestroy() {
        super.onDestroy();
        mainHandler.post(() -> {
            if (speechRecognizer != null) {
                speechRecognizer.destroy();
                speechRecognizer = null;
            }
            if (audioRecorder != null) {
                audioRecorder.stop();
            }
            if (audioPlayer != null) {
                audioPlayer.release();
            }
            if (liveAPIClient != null) {
                liveAPIClient.disconnect();
            }
            if (textToSpeech != null) {
                textToSpeech.stop();
                textToSpeech.shutdown();
            }
            marvinCallback = null;
            mqttCallback = null;
        });
    }
    
    /**
     * Called when service is bound
     * @param intent Binding intent
     * @return Binder instance
     */
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }
    
    /**
     * Checks if voice control is currently active
     * @return True if voice control is active
     */
    public boolean isVoiceActive() {
        return isVoiceActive;
    }
    
    /**
     * Stops voice control and resets state
     * Cancels timeout, stops recording, and disconnects from Live API
     */
    public void stopVoiceControl() {
        cancelWebsocketTimeout();
        if (audioRecorder != null) {
            audioRecorder.stop();
        }
        if (liveAPIClient != null) {
            liveAPIClient.disconnect();
        }
        isVoiceActive = false;
        updateNotification("Listening for 'Marvin'...");
    }
}
