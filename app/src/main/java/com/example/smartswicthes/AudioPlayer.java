package com.example.smartswicthes;

import android.media.AudioFormat;
import android.media.AudioTrack;
import android.util.Log;

/**
 * Audio Player for Google Live API responses
 * Plays PCM16 audio at 24kHz (or 16kHz) from Marvin's responses
 */
public class AudioPlayer {
    private static final String TAG = "AudioPlayer";
    
    private static final int SAMPLE_RATE = 24000; // 24kHz for Live API responses
    private static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_OUT_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;
    
    private AudioTrack audioTrack;
    private int bufferSize;
    
    public AudioPlayer() {
        bufferSize = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
        if (bufferSize == AudioTrack.ERROR_BAD_VALUE || bufferSize == AudioTrack.ERROR) {
            Log.e(TAG, "Invalid buffer size");
            bufferSize = SAMPLE_RATE * 2; // Fallback
        }
    }
    
    public void play(byte[] audioData) {
        if (audioData == null || audioData.length == 0) {
            return;
        }
        
        try {
            // Stop any existing playback
            stop();
            
            // Create new AudioTrack
            audioTrack = new AudioTrack(
                    android.media.AudioManager.STREAM_MUSIC,
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSize,
                    AudioTrack.MODE_STREAM
            );
            
            if (audioTrack.getState() != AudioTrack.STATE_INITIALIZED) {
                Log.e(TAG, "AudioTrack initialization failed");
                return;
            }
            
            audioTrack.play();
            audioTrack.write(audioData, 0, audioData.length);
            
            Log.d(TAG, "Playing audio: " + audioData.length + " bytes");
        } catch (Exception e) {
            Log.e(TAG, "Error playing audio", e);
        }
    }
    
    public void stop() {
        if (audioTrack != null) {
            try {
                if (audioTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                    audioTrack.stop();
                }
                audioTrack.release();
                audioTrack = null;
            } catch (Exception e) {
                Log.e(TAG, "Error stopping audio track", e);
            }
        }
    }
    
    public void release() {
        stop();
    }
}

