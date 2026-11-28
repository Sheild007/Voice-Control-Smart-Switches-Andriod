package com.example.smartswicthes;

import android.media.AudioFormat;
import android.media.AudioTrack;
import android.util.Log;

/**
 * Audio Player for Google Live API responses
 * 
 * Plays PCM16 audio at 24kHz from Marvin's voice responses.
 * Handles audio playback for real-time voice interactions.
 * 
 * Features:
 * - PCM16 audio playback at 24kHz
 * - Stream mode for continuous playback
 * - Resource cleanup on stop/release
 */
public class AudioPlayer {
    private static final String TAG = "AudioPlayer";
    
    private static final int SAMPLE_RATE = 24000;
    private static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_OUT_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;
    
    private AudioTrack audioTrack;
    private int bufferSize;
    
    /**
     * Creates a new AudioPlayer instance
     * Calculates optimal buffer size for audio playback
     */
    public AudioPlayer() {
        bufferSize = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
        if (bufferSize == AudioTrack.ERROR_BAD_VALUE || bufferSize == AudioTrack.ERROR) {
            Log.e(TAG, "Invalid buffer size");
            bufferSize = SAMPLE_RATE * 2;
        }
    }
    
    /**
     * Plays audio data through the device speaker
     * Stops any existing playback before starting new audio
     * @param audioData PCM16 audio bytes to play
     */
    public void play(byte[] audioData) {
        if (audioData == null || audioData.length == 0) {
            return;
        }
        
        try {
            stop();
            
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
    
    /**
     * Stops audio playback and releases AudioTrack resources
     */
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
    
    /**
     * Releases all resources
     * Alias for stop() method
     */
    public void release() {
        stop();
    }
}
