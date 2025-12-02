package com.example.smartswicthes;

import android.util.Log;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

/**
 * Google Live API WebSocket Client
 * Handles connection to Google's Live API for voice interactions with Marvin
 */
public class LiveAPIClient {
    private static final String TAG = "LiveAPIClient";
    
    // Google Live API configuration
    private static final String API_KEY = "your-api-key"; // Your API key
    private static final String LIVE_API_URL = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1alpha.GenerativeService.BidiGenerateContent?key=" + API_KEY;
    
    private WebSocket webSocket;
    private OkHttpClient client;
    private LiveAPIListener listener;
    private boolean isConnected = false;
    private Gson gson = new Gson();
    
    public interface LiveAPIListener {
        void onConnected();
        void onDisconnected();
        void onError(String error);
        void onAudioReceived(byte[] audioData);
        void onToolCall(String action); // "on" or "off"
        void onTextReceived(String text);
    }
    
    public LiveAPIClient(LiveAPIListener listener) {
        this.listener = listener;
        this.client = new OkHttpClient.Builder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .build();
    }
    
    public void connect() {
        if (isConnected) {
            Log.d(TAG, "Already connected");
            return;
        }
        
        try {
            Request request = new Request.Builder()
                    .url(LIVE_API_URL)
                    .build();
            
            webSocket = client.newWebSocket(request, new WebSocketListener() {
                @Override
                public void onOpen(WebSocket webSocket, Response response) {
                    Log.d(TAG, "WebSocket connected");
                    isConnected = true;
                    sendSetupMessage();
                    if (listener != null) {
                        listener.onConnected();
                    }
                }
                
                @Override
                public void onMessage(WebSocket webSocket, String text) {
                    handleMessage(text);
                }
                
                @Override
                public void onMessage(WebSocket webSocket, ByteString bytes) {
                    // Handle binary messages - Google Live API sends protobuf-encoded messages
                    Log.d(TAG, "Received binary message: " + bytes.size() + " bytes");
                    
                    // Try to decode as UTF-8 string first (some messages might be JSON)
                    try {
                        String text = bytes.utf8();
                        Log.d(TAG, "Binary message as UTF-8: " + text);
                        // Check if it's valid JSON
                        if (text.trim().startsWith("{") || text.trim().startsWith("[")) {
                            handleMessage(text);
                            return;
                        }
                    } catch (Exception e) {
                        // Not UTF-8, continue to protobuf decoding
                    }
                    
                    // Decode as protobuf
                    try {
                        ProtobufDecoder decoder = new ProtobufDecoder();
                        JsonObject decoded = decoder.decode(bytes.toByteArray());
                        Log.d(TAG, "Decoded protobuf: " + decoded.toString());
                        
                        // Convert to Live API message format
                        JsonObject message = decoder.convertToLiveAPIMessage(decoded);
                        Log.d(TAG, "Converted message: " + message.toString());
                        
                        // Process the message
                        if (message.has("setupComplete")) {
                            Log.d(TAG, "Setup complete (from protobuf)");
                            return;
                        }
                        
                        if (message.has("toolCall")) {
                            JsonObject toolCall = message.getAsJsonObject("toolCall");
                            processToolCall(toolCall);
                            return;
                        }
                        
                        if (message.has("serverContent")) {
                            JsonObject serverContent = message.getAsJsonObject("serverContent");
                            processServerContent(serverContent);
                            return;
                        }
                        
                        // If we couldn't convert it, try processing the raw decoded data
                        processDecodedProtobuf(decoded);
                        
                    } catch (Exception e) {
                        Log.e(TAG, "Error decoding protobuf message", e);
                        // Last resort: try to see if there's any readable text
                        try {
                            String hex = bytes.hex();
                            Log.d(TAG, "Binary message as hex (first 200 chars): " + 
                                hex.substring(0, Math.min(200, hex.length())));
                        } catch (Exception e2) {
                            Log.e(TAG, "Error converting to hex", e2);
                        }
                    }
                }
                
                @Override
                public void onClosing(WebSocket webSocket, int code, String reason) {
                    Log.d(TAG, "WebSocket closing: " + reason);
                    isConnected = false;
                }
                
                @Override
                public void onClosed(WebSocket webSocket, int code, String reason) {
                    Log.d(TAG, "WebSocket closed");
                    isConnected = false;
                    if (listener != null) {
                        listener.onDisconnected();
                    }
                }
                
                @Override
                public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                    Log.e(TAG, "WebSocket failure", t);
                    isConnected = false;
                    if (listener != null) {
                        listener.onError(t.getMessage());
                    }
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error connecting to Live API", e);
            if (listener != null) {
                listener.onError(e.getMessage());
            }
        }
    }
    
    private void sendSetupMessage() {
        try {
            JsonObject setup = new JsonObject();
            JsonObject setupConfig = new JsonObject();
            
            // Model configuration
            setupConfig.addProperty("model", "models/gemini-2.0-flash-exp");
            
            // Response modality - audio
            JsonObject generationConfig = new JsonObject();
            com.google.gson.JsonArray responseModalities = new com.google.gson.JsonArray();
            responseModalities.add("AUDIO");
            generationConfig.add("response_modalities", responseModalities);
            
            // Speech config
            JsonObject speechConfig = new JsonObject();
            JsonObject voiceConfig = new JsonObject();
            JsonObject prebuiltVoiceConfig = new JsonObject();
            prebuiltVoiceConfig.addProperty("voice_name", "Aoede");
            voiceConfig.add("prebuilt_voice_config", prebuiltVoiceConfig);
            speechConfig.add("voice_config", voiceConfig);
            generationConfig.add("speech_config", speechConfig);
            
            setupConfig.add("generation_config", generationConfig);
            
            // System instruction - Marvin agent
            JsonObject systemInstruction = new JsonObject();
            com.google.gson.JsonArray parts = new com.google.gson.JsonArray();
            JsonObject textPart = new JsonObject();
            textPart.addProperty("text", 
                "You are Marvin, a voice-controlled smart switch assistant. Your name is always Marvin.\n\n" +
                "You ONLY respond to these two voice commands:\n" +
                "1. \"hey marvin turn on the light\" - when you hear this, you must call the control_light function with action=\"on\"\n" +
                "2. \"hey marvin turn off the light\" - when you hear this, you must call the control_light function with action=\"off\"\n\n" +
                "When you detect either command, immediately call the control_light function with the appropriate action. " +
                "Then respond briefly as Marvin confirming the action (e.g., \"Light on\" or \"Light off\").\n\n" +
                "IMPORTANT: If you hear silence or background noise, do NOT respond. Only respond when you clearly hear one of the two commands above. " +
                "Do not repeat responses. After responding to a command, wait for the next clear command.");
            parts.add(textPart);
            systemInstruction.add("parts", parts);
            setupConfig.add("system_instruction", systemInstruction);
            
            // Function declaration for control_light
            JsonObject tools = new JsonObject();
            com.google.gson.JsonArray functionDeclarations = new com.google.gson.JsonArray();
            JsonObject controlLightFunction = new JsonObject();
            controlLightFunction.addProperty("name", "control_light");
            controlLightFunction.addProperty("description", "Called when the user wants to turn the light on or off.");
            
            JsonObject parameters = new JsonObject();
            parameters.addProperty("type", "OBJECT");
            JsonObject properties = new JsonObject();
            JsonObject actionProperty = new JsonObject();
            actionProperty.addProperty("type", "STRING");
            actionProperty.addProperty("description", "The action to perform on the light. Must be either \"on\" or \"off\".");
            com.google.gson.JsonArray enumValues = new com.google.gson.JsonArray();
            enumValues.add("on");
            enumValues.add("off");
            actionProperty.add("enum", enumValues);
            properties.add("action", actionProperty);
            parameters.add("properties", properties);
            com.google.gson.JsonArray required = new com.google.gson.JsonArray();
            required.add("action");
            parameters.add("required", required);
            controlLightFunction.add("parameters", parameters);
            
            functionDeclarations.add(controlLightFunction);
            JsonObject functionDeclarationsTool = new JsonObject();
            functionDeclarationsTool.add("function_declarations", functionDeclarations);
            com.google.gson.JsonArray toolsArray = new com.google.gson.JsonArray();
            toolsArray.add(functionDeclarationsTool);
            setupConfig.add("tools", toolsArray);
            
            setup.add("setup", setupConfig);
            
            String setupJson = gson.toJson(setup);
            Log.d(TAG, "Sending setup: " + setupJson);
            webSocket.send(setupJson);
            
        } catch (Exception e) {
            Log.e(TAG, "Error sending setup message", e);
        }
    }
    
    private void handleMessage(String text) {
        try {
            Log.d(TAG, "=== Received message ===");
            Log.d(TAG, "Message length: " + text.length());
            Log.d(TAG, "Message content: " + text);
            JsonObject message = gson.fromJson(text, JsonObject.class);
            
            // Check for setup complete
            if (message.has("setupComplete")) {
                Log.d(TAG, "Setup complete");
                return;
            }
            
            // Check for tool call
            if (message.has("toolCall")) {
                processToolCall(message.getAsJsonObject("toolCall"));
                return;
            }
            
            // Check for server content (audio/text)
            if (message.has("serverContent")) {
                processServerContent(message.getAsJsonObject("serverContent"));
            }
            
        } catch (Exception e) {
            Log.e(TAG, "Error handling message", e);
        }
    }
    
    private void sendToolResponse(String toolCallId, String action) {
        try {
            JsonObject response = new JsonObject();
            JsonObject toolResponse = new JsonObject();
            com.google.gson.JsonArray functionResponses = new com.google.gson.JsonArray();
            JsonObject functionResponse = new JsonObject();
            functionResponse.addProperty("id", toolCallId);
            functionResponse.addProperty("name", "control_light");
            JsonObject responseData = new JsonObject();
            JsonObject output = new JsonObject();
            output.addProperty("success", true);
            output.addProperty("action", action);
            responseData.add("output", output);
            functionResponse.add("response", responseData);
            functionResponses.add(functionResponse);
            toolResponse.add("functionResponses", functionResponses);
            response.add("toolResponse", toolResponse);
            
            String responseJson = gson.toJson(response);
            Log.d(TAG, "Sending tool response: " + responseJson);
            webSocket.send(responseJson);
        } catch (Exception e) {
            Log.e(TAG, "Error sending tool response", e);
        }
    }
    
    public void sendAudioChunk(String base64Audio) {
        if (!isConnected || webSocket == null) {
            Log.w(TAG, "Cannot send audio: connected=" + isConnected + ", websocket=" + (webSocket != null));
            return;
        }
        
        try {
            JsonObject message = new JsonObject();
            JsonObject realtimeInput = new JsonObject();
            com.google.gson.JsonArray mediaChunks = new com.google.gson.JsonArray();
            JsonObject mediaChunk = new JsonObject();
            mediaChunk.addProperty("mimeType", "audio/pcm;rate=16000");
            mediaChunk.addProperty("data", base64Audio);
            mediaChunks.add(mediaChunk);
            realtimeInput.add("mediaChunks", mediaChunks);
            message.add("realtimeInput", realtimeInput);
            
            String messageJson = gson.toJson(message);
            Log.d(TAG, "Sending audio chunk, size: " + base64Audio.length() + " chars");
            webSocket.send(messageJson);
        } catch (Exception e) {
            Log.e(TAG, "Error sending audio chunk", e);
        }
    }
    
    public void disconnect() {
        if (webSocket != null) {
            webSocket.close(1000, "Normal closure");
            webSocket = null;
        }
        isConnected = false;
    }
    
    public boolean isConnected() {
        return isConnected;
    }
    
    /**
     * Process tool call from decoded message
     */
    private void processToolCall(JsonObject toolCall) {
        Log.d(TAG, "✅ Tool call detected!");
        Log.d(TAG, "Tool call object: " + toolCall.toString());
        
        if (toolCall.has("functionCalls")) {
            com.google.gson.JsonArray functionCalls = toolCall.getAsJsonArray("functionCalls");
            Log.d(TAG, "Function calls count: " + functionCalls.size());
            
            for (int i = 0; i < functionCalls.size(); i++) {
                JsonObject fc = functionCalls.get(i).getAsJsonObject();
                String functionName = fc.has("name") ? fc.get("name").getAsString() : "unknown";
                Log.d(TAG, "Function call #" + i + ": " + functionName);
                
                if (functionName.equals("control_light")) {
                    JsonObject args = fc.getAsJsonObject("args");
                    String action = args.get("action").getAsString();
                    Log.d(TAG, "✅✅✅ CONTROL_LIGHT Tool call received: action=" + action);
                    
                    // Send tool response
                    String toolCallId = fc.has("id") ? fc.get("id").getAsString() : "";
                    sendToolResponse(toolCallId, action);
                    
                    // Notify listener
                    if (listener != null) {
                        Log.d(TAG, "Notifying listener with action: " + action);
                        listener.onToolCall(action);
                    } else {
                        Log.e(TAG, "Listener is null!");
                    }
                }
            }
        } else {
            Log.d(TAG, "No functionCalls in toolCall");
        }
    }
    
    /**
     * Process server content (audio/text) from decoded message
     */
    private void processServerContent(JsonObject serverContent) {
        if (serverContent.has("modelTurn")) {
            JsonObject modelTurn = serverContent.getAsJsonObject("modelTurn");
            if (modelTurn.has("parts")) {
                com.google.gson.JsonArray parts = modelTurn.getAsJsonArray("parts");
                
                for (int i = 0; i < parts.size(); i++) {
                    JsonObject part = parts.get(i).getAsJsonObject();
                    
                    // Handle audio
                    if (part.has("inlineData")) {
                        JsonObject inlineData = part.getAsJsonObject("inlineData");
                        String mimeType = inlineData.get("mimeType").getAsString();
                        if (mimeType.startsWith("audio/pcm")) {
                            String base64Audio = inlineData.get("data").getAsString();
                            byte[] audioData = Base64.getDecoder().decode(base64Audio);
                            if (listener != null) {
                                listener.onAudioReceived(audioData);
                            }
                        }
                    }
                    
                    // Handle text
                    if (part.has("text")) {
                        String textContent = part.get("text").getAsString();
                        if (listener != null) {
                            listener.onTextReceived(textContent);
                        }
                    }
                }
            }
        }
    }
    
    /**
     * Process raw decoded protobuf when we can't convert it to standard format
     */
    private void processDecodedProtobuf(JsonObject decoded) {
        Log.d(TAG, "Processing raw decoded protobuf: " + decoded.toString());
        
        // Try to find tool call data in any field
        String decodedStr = decoded.toString().toLowerCase();
        if (decodedStr.contains("control_light") || decodedStr.contains("function")) {
            // Might be a tool call, try to extract
            Log.d(TAG, "Found potential tool call in decoded data");
            // Look for "on" or "off" values
            if (decodedStr.contains("\"on\"") || decodedStr.contains("'on'")) {
                Log.d(TAG, "✅✅✅ Found 'on' action in decoded data!");
                if (listener != null) {
                    listener.onToolCall("on");
                }
            } else if (decodedStr.contains("\"off\"") || decodedStr.contains("'off'")) {
                Log.d(TAG, "✅✅✅ Found 'off' action in decoded data!");
                if (listener != null) {
                    listener.onToolCall("off");
                }
            }
        }
    }
}

