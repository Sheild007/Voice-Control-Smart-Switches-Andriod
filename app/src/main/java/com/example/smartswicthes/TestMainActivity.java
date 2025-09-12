package com.example.smartswicthes;

import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

/**
 * Simple test activity to verify basic app functionality
 */
public class TestMainActivity extends AppCompatActivity {

    private static final String TAG = "TestMainActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            Log.d(TAG, "Starting simple test activity");

            // Test basic layout loading
            setContentView(R.layout.activity_main);

            Toast.makeText(this, "App started successfully!", Toast.LENGTH_LONG).show();
            Log.d(TAG, "Test activity created successfully");

        } catch (Exception e) {
            Log.e(TAG, "Error in test activity", e);
            Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
