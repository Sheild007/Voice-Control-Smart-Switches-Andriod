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
 * Records audio at 16kHz PCM16 format and converts to base64 for transmission
 */
public class AudioRecorder {
    private static final String TAG = "AudioRecorder";
    
    private static final int SAMPLE_RATE = 16000; // 16kHz as required by Live API
    private static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;
    private static final int BUFFER_SIZE_MULTIPLIER = 2;
    
    private AudioRecord audioRecord;
    private boolean isRecording = false;
    private boolean isPaused = false; // Pause sending audio after command
    private Thread recordingThread;
    private AudioDataCallback callback;
    private int bufferSize;
    
    // Voice Activity Detection (VAD) threshold
    private static final double SILENCE_THRESHOLD = 500.0; // Adjust based on testing
    private static final int SILENCE_DURATION_MS = 2000; // 2 seconds of silence before pausing
    private long lastSoundTime = 0;
    
    public interface AudioDataCallback {
        void onAudioData(String base64Audio);
    }
    
    public AudioRecorder(AudioDataCallback callback) {
        this.callback = callback;
        bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
        if (bufferSize == AudioRecord.ERROR_BAD_VALUE || bufferSize == AudioRecord.ERROR) {
            Log.e(TAG, "Invalid buffer size");
            bufferSize = SAMPLE_RATE * 2; // Fallback
        }
        bufferSize *= BUFFER_SIZE_MULTIPLIER;
    }
    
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
    
    private void recordAudio() {
        byte[] buffer = new byte[bufferSize];
        
        while (isRecording && audioRecord != null) {
            try {
                int bytesRead = audioRecord.read(buffer, 0, buffer.length);
                
                if (bytesRead > 0) {
                    // Calculate audio volume for VAD
                    double volume = calculateVolume(buffer, bytesRead);
                    long currentTime = System.currentTimeMillis();
                    
                    // Check if there's sound
                    if (volume > SILENCE_THRESHOLD) {
                        lastSoundTime = currentTime;
                    }
                    
                    // Only send audio if:
                    // 1. Not paused (after command detection)
                    // 2. There's current sound OR there was recent sound (within silence duration)
                    boolean hasCurrentSound = volume > SILENCE_THRESHOLD;
                    boolean hasRecentSound = lastSoundTime > 0 && 
                        (currentTime - lastSoundTime) < SILENCE_DURATION_MS;
                    boolean shouldSend = !isPaused && (hasCurrentSound || hasRecentSound);
                    
                    if (shouldSend) {
                        // Convert to base64
                        String base64Audio = Base64.encodeToString(buffer, 0, bytesRead, Base64.NO_WRAP);
                        Log.d(TAG, "Audio chunk recorded: " + bytesRead + " bytes, volume: " + String.format("%.2f", volume));
                        
                        if (callback != null) {
                            callback.onAudioData(base64Audio);
                        } else {
                            Log.w(TAG, "Audio callback is null!");
                        }
                    } else {
                        // Silence detected, don't send
                        if (volume > 0) { // Only log occasionally to avoid spam
                            Log.d(TAG, "Silence detected, not sending audio. Volume: " + String.format("%.2f", volume));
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
     * Calculate RMS (Root Mean Square) volume of audio buffer
     */
    private double calculateVolume(byte[] buffer, int length) {
        long sum = 0;
        for (int i = 0; i < length; i += 2) {
            if (i + 1 < length) {
                // Convert bytes to 16-bit sample
                short sample = (short) ((buffer[i] & 0xFF) | (buffer[i + 1] << 8));
                sum += sample * sample;
            }
        }
        double mean = sum / (length / 2.0);
        return Math.sqrt(mean);
    }
    
    /**
     * Pause sending audio (used after command detection)
     */
    public void pauseSending() {
        isPaused = true;
        lastSoundTime = 0; // Reset sound detection
        Log.d(TAG, "Audio sending paused");
    }
    
    /**
     * Resume sending audio
     */
    public void resumeSending() {
        isPaused = false;
        lastSoundTime = 0; // Reset - will be set when actual sound is detected
        Log.d(TAG, "Audio sending resumed - waiting for sound");
    }
    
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
    
    public boolean isRecording() {
        return isRecording;
    }
}

