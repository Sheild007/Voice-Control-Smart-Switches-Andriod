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
 * 
 * Decodes protobuf-encoded binary messages from the Live API into JSON format.
 * Since the .proto schema is not available, decoding is based on protobuf wire format.
 * 
 * Features:
 * - Protobuf wire format decoding
 * - Varint reading
 * - String and embedded message detection
 * - Conversion to Live API message format
 */
public class ProtobufDecoder {
    private static final String TAG = "ProtobufDecoder";
    private final Gson gson = new Gson();
    
    /**
     * Decodes protobuf binary message to JSON-like structure
     * Handles varint, fixed64, length-delimited, and fixed32 wire types
     * @param data Binary protobuf data
     * @return Decoded JSON object with field mappings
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
                    case 0:
                        long value = readVarint(buffer);
                        result.addProperty("field_" + fieldNumber, value);
                        break;
                    case 1:
                        long fixed64 = buffer.getLong();
                        result.addProperty("field_" + fieldNumber, fixed64);
                        break;
                    case 2:
                        int length = (int) readVarint(buffer);
                        byte[] bytes = new byte[length];
                        buffer.get(bytes);
                        
                        String str = tryDecodeString(bytes);
                        if (str != null) {
                            result.addProperty("field_" + fieldNumber, str);
                        } else {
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
                    case 5:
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
    
    /**
     * Reads a varint (variable-length integer) from the buffer
     * @param buffer ByteBuffer to read from
     * @return Decoded varint value
     */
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
    
    /**
     * Attempts to decode bytes as UTF-8 string
     * @param bytes Byte array to decode
     * @return Decoded string or null if not valid UTF-8
     */
    private String tryDecodeString(byte[] bytes) {
        try {
            String str = new String(bytes, "UTF-8");
            for (char c : str.toCharArray()) {
                if (c < 32 && c != '\n' && c != '\r' && c != '\t') {
                    return null;
                }
            }
            return str;
        } catch (Exception e) {
            return null;
        }
    }
    
    /**
     * Converts decoded protobuf fields to Live API message format
     * Maps protobuf fields to expected JSON structure (toolCall, serverContent, etc.)
     * @param decoded Decoded protobuf JSON object
     * @return Converted Live API message format
     */
    public JsonObject convertToLiveAPIMessage(JsonObject decoded) {
        JsonObject message = new JsonObject();
        
        if (decoded.has("field_1") && decoded.get("field_1").getAsLong() == 1) {
            message.addProperty("setupComplete", true);
            return message;
        }
        
        for (String key : decoded.keySet()) {
            if (key.startsWith("field_") && decoded.get(key).isJsonObject()) {
                JsonObject embedded = decoded.getAsJsonObject(key);
                if (hasFunctionCalls(embedded)) {
                    message.add("toolCall", convertToolCall(embedded));
                    return message;
                }
                if (hasModelTurn(embedded)) {
                    message.add("serverContent", convertServerContent(embedded));
                    return message;
                }
            }
        }
        
        return decoded;
    }
    
    /**
     * Checks if JSON object contains function call indicators
     * @param obj JSON object to check
     * @return True if function calls detected
     */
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
    
    /**
     * Checks if JSON object contains model turn indicators
     * @param obj JSON object to check
     * @return True if model turn detected
     */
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
    
    /**
     * Converts decoded tool call structure to Live API format
     * @param decoded Decoded protobuf JSON object
     * @return Tool call in Live API format
     */
    private JsonObject convertToolCall(JsonObject decoded) {
        JsonObject toolCall = new JsonObject();
        JsonArray functionCalls = new JsonArray();
        
        extractFunctionCalls(decoded, functionCalls);
        
        if (functionCalls.size() > 0) {
            toolCall.add("functionCalls", functionCalls);
        }
        
        return toolCall;
    }
    
    /**
     * Recursively extracts function calls from decoded structure
     * @param obj JSON object to search
     * @param result Array to add function calls to
     */
    private void extractFunctionCalls(JsonObject obj, JsonArray result) {
        for (String key : obj.keySet()) {
            if (obj.get(key).isJsonObject()) {
                JsonObject embedded = obj.getAsJsonObject(key);
                if (embedded.has("field_1") || embedded.has("field_2")) {
                    JsonObject fc = new JsonObject();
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
    
    /**
     * Extracts function call data (name, args, id) from decoded structure
     * @param obj JSON object containing function call data
     * @param result JSON object to populate with extracted data
     */
    private void extractFunctionCallData(JsonObject obj, JsonObject result) {
        for (String key : obj.keySet()) {
            if (obj.get(key).isJsonPrimitive()) {
                String str = obj.get(key).getAsString();
                if (str != null && str.length() > 0 && str.length() < 100) {
                    if (!result.has("name")) {
                        result.addProperty("name", str);
                    } else if (!result.has("id")) {
                        result.addProperty("id", str);
                    }
                }
            } else if (obj.get(key).isJsonObject()) {
                JsonObject args = obj.getAsJsonObject(key);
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
    
    /**
     * Converts decoded server content structure to Live API format
     * @param decoded Decoded protobuf JSON object
     * @return Server content in Live API format
     */
    private JsonObject convertServerContent(JsonObject decoded) {
        JsonObject serverContent = new JsonObject();
        JsonObject modelTurn = new JsonObject();
        JsonArray parts = new JsonArray();
        
        extractParts(decoded, parts);
        
        if (parts.size() > 0) {
            modelTurn.add("parts", parts);
            serverContent.add("modelTurn", modelTurn);
        }
        
        return serverContent;
    }
    
    /**
     * Recursively extracts audio/text parts from decoded structure
     * @param obj JSON object to search
     * @param result Array to add parts to
     */
    private void extractParts(JsonObject obj, JsonArray result) {
        for (String key : obj.keySet()) {
            if (key.contains("audio") || key.contains("pcm")) {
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
