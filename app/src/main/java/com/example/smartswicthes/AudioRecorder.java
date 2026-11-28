package com.example.smartswicthes;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Base64;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Audio Recorder for Google Live API
 * 
 * Records audio from the device microphone at 16kHz PCM16 format
 * and converts it to base64 for transmission to the Live API.
 * 
 * Features:
 * - Continuous audio recording
 * - Voice Activity Detection (VAD) to filter silence
 * - Pause/resume functionality for command processing
 * - Base64 encoding for API transmission
 */
public class AudioRecorder {
    private static final String TAG = "AudioRecorder";
    
    private static final int SAMPLE_RATE = 16000;
    private static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;
    private static final int BUFFER_SIZE_MULTIPLIER = 2;
    
    private AudioRecord audioRecord;
    private boolean isRecording = false;
    private boolean isPaused = false;
    private Thread recordingThread;
    private AudioDataCallback callback;
    private int bufferSize;
    
    private static final double SILENCE_THRESHOLD = 500.0;
    private static final int SILENCE_DURATION_MS = 2000;
    private long lastSoundTime = 0;
    
    /**
     * Callback interface for audio data
     */
    public interface AudioDataCallback {
        /**
         * Called when audio chunk is ready for transmission
         * @param base64Audio Base64-encoded audio data
         */
        void onAudioData(String base64Audio);
    }
    
    /**
     * Creates a new AudioRecorder instance
     * @param callback Callback for audio data
     */
    public AudioRecorder(AudioDataCallback callback) {
        this.callback = callback;
        bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
        if (bufferSize == AudioRecord.ERROR_BAD_VALUE || bufferSize == AudioRecord.ERROR) {
            Log.e(TAG, "Invalid buffer size");
            bufferSize = SAMPLE_RATE * 2;
        }
        bufferSize *= BUFFER_SIZE_MULTIPLIER;
    }
    
    /**
     * Starts audio recording
     * Initializes AudioRecord and begins recording thread
     */
    public void start() {
        if (isRecording) {
            Log.w(TAG, "Already recording");
            return;
        }
        
        try {
            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSize
            );
            
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord initialization failed");
                return;
            }
            
            audioRecord.startRecording();
            isRecording = true;
            
            recordingThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    recordAudio();
                }
            });
            recordingThread.start();
            
            Log.d(TAG, "Audio recording started");
        } catch (Exception e) {
            Log.e(TAG, "Error starting audio recording", e);
            isRecording = false;
        }
    }
    
    /**
     * Main recording loop running in background thread
     * Reads audio data, applies VAD, and sends to callback
     */
    private void recordAudio() {
        byte[] buffer = new byte[bufferSize];
        
        while (isRecording && audioRecord != null) {
            try {
                int bytesRead = audioRecord.read(buffer, 0, buffer.length);
                
                if (bytesRead > 0) {
                    double volume = calculateVolume(buffer, bytesRead);
                    long currentTime = System.currentTimeMillis();
                    
                    if (volume > SILENCE_THRESHOLD) {
                        lastSoundTime = currentTime;
                    }
                    
                    boolean hasCurrentSound = volume > SILENCE_THRESHOLD;
                    boolean hasRecentSound = lastSoundTime > 0 && 
                        (currentTime - lastSoundTime) < SILENCE_DURATION_MS;
                    boolean shouldSend = !isPaused && (hasCurrentSound || hasRecentSound);
                    
                    if (shouldSend) {
                        String base64Audio = Base64.encodeToString(buffer, 0, bytesRead, Base64.NO_WRAP);
                        Log.d(TAG, "Audio chunk recorded: " + bytesRead + " bytes, volume: " + String.format("%.2f", volume));
                        
                        if (callback != null) {
                            callback.onAudioData(base64Audio);
                        } else {
                            Log.w(TAG, "Audio callback is null!");
                        }
                    }
                } else if (bytesRead == AudioRecord.ERROR_INVALID_OPERATION) {
                    Log.e(TAG, "Invalid operation");
                    break;
                } else if (bytesRead == AudioRecord.ERROR_BAD_VALUE) {
                    Log.e(TAG, "Bad value");
                    break;
                }
            } catch (Exception e) {
                Log.e(TAG, "Error reading audio data", e);
                break;
            }
        }
    }
    
    /**
     * Calculates RMS (Root Mean Square) volume of audio buffer
     * Used for Voice Activity Detection
     * @param buffer Audio buffer
     * @param length Number of bytes to process
     * @return RMS volume value
     */
    private double calculateVolume(byte[] buffer, int length) {
        long sum = 0;
        for (int i = 0; i < length; i += 2) {
            if (i + 1 < length) {
                short sample = (short) ((buffer[i] & 0xFF) | (buffer[i + 1] << 8));
                sum += sample * sample;
            }
        }
        double mean = sum / (length / 2.0);
        return Math.sqrt(mean);
    }
    
    /**
     * Pauses sending audio (used after command detection)
     * Prevents re-processing of the same command
     */
    public void pauseSending() {
        isPaused = true;
        lastSoundTime = 0;
        Log.d(TAG, "Audio sending paused");
    }
    
    /**
     * Resumes sending audio
     * Resets sound detection to wait for new input
     */
    public void resumeSending() {
        isPaused = false;
        lastSoundTime = 0;
        Log.d(TAG, "Audio sending resumed - waiting for sound");
    }
    
    /**
     * Stops audio recording and releases resources
     */
    public void stop() {
        if (!isRecording) {
            return;
        }
        
        isRecording = false;
        
        if (audioRecord != null) {
            try {
                audioRecord.stop();
                audioRecord.release();
                audioRecord = null;
            } catch (Exception e) {
                Log.e(TAG, "Error stopping audio record", e);
            }
        }
        
        if (recordingThread != null) {
            try {
                recordingThread.join(1000);
            } catch (InterruptedException e) {
                Log.e(TAG, "Error joining recording thread", e);
            }
            recordingThread = null;
        }
        
        Log.d(TAG, "Audio recording stopped");
    }
    
    /**
     * Checks if recording is currently active
     * @return True if recording, false otherwise
     */
    public boolean isRecording() {
        return isRecording;
    }
}
