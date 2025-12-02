package com.example.smartswicthes;

import android.util.Log;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Manual protobuf decoder for Google Live API messages
 * Since we don't have the .proto schema, we'll decode based on wire format
 */
public class ProtobufDecoder {
    private static final String TAG = "ProtobufDecoder";
    private final Gson gson = new Gson();
    
    /**
     * Decode protobuf binary message to JSON-like structure
     * This is a simplified decoder that handles the expected Live API message structure
     */
    public JsonObject decode(byte[] data) {
        try {
            ByteBuffer buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            JsonObject result = new JsonObject();
            
            while (buffer.hasRemaining()) {
                long tag = readVarint(buffer);
                if (tag == 0) break;
                
                int fieldNumber = (int)(tag >> 3);
                int wireType = (int)(tag & 0x7);
                
                switch (wireType) {
                    case 0: // Varint
                        long value = readVarint(buffer);
                        result.addProperty("field_" + fieldNumber, value);
                        break;
                    case 1: // 64-bit
                        long fixed64 = buffer.getLong();
                        result.addProperty("field_" + fieldNumber, fixed64);
                        break;
                    case 2: // Length-delimited (string, bytes, embedded message)
                        int length = (int) readVarint(buffer);
                        byte[] bytes = new byte[length];
                        buffer.get(bytes);
                        
                        // Try to decode as string first
                        String str = tryDecodeString(bytes);
                        if (str != null) {
                            result.addProperty("field_" + fieldNumber, str);
                        } else {
                            // Try to decode as embedded message
                            try {
                                JsonObject embedded = decode(bytes);
                                if (embedded.size() > 0) {
                                    result.add("field_" + fieldNumber, embedded);
                                } else {
                                    result.addProperty("field_" + fieldNumber + "_bytes", 
                                        android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP));
                                }
                            } catch (Exception e) {
                                result.addProperty("field_" + fieldNumber + "_bytes", 
                                    android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP));
                            }
                        }
                        break;
                    case 5: // 32-bit
                        int fixed32 = buffer.getInt();
                        result.addProperty("field_" + fieldNumber, fixed32);
                        break;
                    default:
                        Log.w(TAG, "Unknown wire type: " + wireType);
                        break;
                }
            }
            
            return result;
        } catch (Exception e) {
            Log.e(TAG, "Error decoding protobuf", e);
            return new JsonObject();
        }
    }
    
    private long readVarint(ByteBuffer buffer) {
        long result = 0;
        int shift = 0;
        while (buffer.hasRemaining()) {
            byte b = buffer.get();
            result |= (long)(b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return result;
            }
            shift += 7;
            if (shift >= 64) {
                throw new RuntimeException("Varint too long");
            }
        }
        return result;
    }
    
    private String tryDecodeString(byte[] bytes) {
        try {
            // Try UTF-8
            String str = new String(bytes, "UTF-8");
            // Check if it's valid printable ASCII/UTF-8
            for (char c : str.toCharArray()) {
                if (c < 32 && c != '\n' && c != '\r' && c != '\t') {
                    return null; // Not a valid string
                }
            }
            return str;
        } catch (Exception e) {
            return null;
        }
    }
    
    /**
     * Convert decoded protobuf fields to Live API message format
     * This maps the protobuf fields to the expected JSON structure
     */
    public JsonObject convertToLiveAPIMessage(JsonObject decoded) {
        JsonObject message = new JsonObject();
        
        // The actual field numbers depend on the .proto schema
        // We'll try to identify patterns based on structure
        
        // Look for setupComplete (usually a boolean field)
        if (decoded.has("field_1") && decoded.get("field_1").getAsLong() == 1) {
            message.addProperty("setupComplete", true);
            return message;
        }
        
        // Look for toolCall (embedded message)
        // Tool calls usually have functionCalls array
        for (String key : decoded.keySet()) {
            if (key.startsWith("field_") && decoded.get(key).isJsonObject()) {
                JsonObject embedded = decoded.getAsJsonObject(key);
                // Check if this looks like a toolCall
                if (hasFunctionCalls(embedded)) {
                    message.add("toolCall", convertToolCall(embedded));
                    return message;
                }
                // Check if this looks like serverContent
                if (hasModelTurn(embedded)) {
                    message.add("serverContent", convertServerContent(embedded));
                    return message;
                }
            }
        }
        
        // If we can't identify the structure, return the raw decoded data
        return decoded;
    }
    
    private boolean hasFunctionCalls(JsonObject obj) {
        for (String key : obj.keySet()) {
            if (key.contains("function") || key.contains("call")) {
                return true;
            }
            if (obj.get(key).isJsonObject()) {
                if (hasFunctionCalls(obj.getAsJsonObject(key))) {
                    return true;
                }
            }
        }
        return false;
    }
    
    private boolean hasModelTurn(JsonObject obj) {
        for (String key : obj.keySet()) {
            if (key.contains("model") || key.contains("turn") || key.contains("part")) {
                return true;
            }
            if (obj.get(key).isJsonObject()) {
                if (hasModelTurn(obj.getAsJsonObject(key))) {
                    return true;
                }
            }
        }
        return false;
    }
    
    private JsonObject convertToolCall(JsonObject decoded) {
        JsonObject toolCall = new JsonObject();
        JsonArray functionCalls = new JsonArray();
        
        // Try to find function call data in the decoded structure
        extractFunctionCalls(decoded, functionCalls);
        
        if (functionCalls.size() > 0) {
            toolCall.add("functionCalls", functionCalls);
        }
        
        return toolCall;
    }
    
    private void extractFunctionCalls(JsonObject obj, JsonArray result) {
        // Look for fields that might contain function call data
        for (String key : obj.keySet()) {
            if (obj.get(key).isJsonObject()) {
                JsonObject embedded = obj.getAsJsonObject(key);
                // Check if this looks like a function call
                if (embedded.has("field_1") || embedded.has("field_2")) {
                    JsonObject fc = new JsonObject();
                    // Try to extract name and args
                    extractFunctionCallData(embedded, fc);
                    if (fc.has("name")) {
                        result.add(fc);
                    }
                } else {
                    extractFunctionCalls(embedded, result);
                }
            }
        }
    }
    
    private void extractFunctionCallData(JsonObject obj, JsonObject result) {
        // Function calls typically have: name (string), args (object), id (string)
        for (String key : obj.keySet()) {
            if (obj.get(key).isJsonPrimitive()) {
                String str = obj.get(key).getAsString();
                if (str != null && str.length() > 0 && str.length() < 100) {
                    // Could be name or id
                    if (!result.has("name")) {
                        result.addProperty("name", str);
                    } else if (!result.has("id")) {
                        result.addProperty("id", str);
                    }
                }
            } else if (obj.get(key).isJsonObject()) {
                // Could be args
                JsonObject args = obj.getAsJsonObject(key);
                // Try to extract action from args
                for (String argKey : args.keySet()) {
                    if (args.get(argKey).isJsonPrimitive()) {
                        String value = args.get(argKey).getAsString();
                        if ("on".equals(value) || "off".equals(value)) {
                            result.add("args", args);
                            break;
                        }
                    }
                }
            }
        }
    }
    
    private JsonObject convertServerContent(JsonObject decoded) {
        JsonObject serverContent = new JsonObject();
        JsonObject modelTurn = new JsonObject();
        JsonArray parts = new JsonArray();
        
        // Try to extract parts (audio/text) from decoded structure
        extractParts(decoded, parts);
        
        if (parts.size() > 0) {
            modelTurn.add("parts", parts);
            serverContent.add("modelTurn", modelTurn);
        }
        
        return serverContent;
    }
    
    private void extractParts(JsonObject obj, JsonArray result) {
        // Look for audio or text data
        for (String key : obj.keySet()) {
            if (key.contains("audio") || key.contains("pcm")) {
                // Found audio data
                JsonObject part = new JsonObject();
                JsonObject inlineData = new JsonObject();
                inlineData.addProperty("mimeType", "audio/pcm;rate=24000");
                if (obj.get(key).isJsonPrimitive()) {
                    inlineData.addProperty("data", obj.get(key).getAsString());
                } else if (obj.get(key).isJsonObject() && obj.getAsJsonObject(key).has("field_1")) {
                    inlineData.addProperty("data", obj.getAsJsonObject(key).get("field_1").getAsString());
                }
                part.add("inlineData", inlineData);
                result.add(part);
            } else if (key.contains("text")) {
                // Found text data
                JsonObject part = new JsonObject();
                if (obj.get(key).isJsonPrimitive()) {
                    part.addProperty("text", obj.get(key).getAsString());
                }
                result.add(part);
            } else if (obj.get(key).isJsonObject()) {
                extractParts(obj.getAsJsonObject(key), result);
            }
        }
    }
}

