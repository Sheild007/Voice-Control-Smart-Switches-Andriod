package com.example.smartswicthes;

import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

/**
 * Minimal diagnostic activity to test basic functionality
 * Use this if the main app is crashing
 */
public class DiagnosticActivity extends AppCompatActivity {

    private static final String TAG = "DiagnosticActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Log.d(TAG, "=== DIAGNOSTIC START ===");

        try {
            // Test 1: Basic activity creation
            Log.d(TAG, "Test 1: Activity creation - OK");

            // Test 2: Simple layout
            TextView textView = new TextView(this);
            textView.setText(
                    "DIAGNOSTIC MODE\n\nApp Basic Functions:\n✅ Activity Created\n✅ TextView Works\n\nTesting MQTT...");
            textView.setPadding(50, 50, 50, 50);
            textView.setTextSize(16);
            setContentView(textView);

            Log.d(TAG, "Test 2: Simple layout - OK");

            // Test 3: Toast notification
            Toast.makeText(this, "Diagnostic: App started successfully!", Toast.LENGTH_LONG).show();
            Log.d(TAG, "Test 3: Toast notification - OK");

            // Test 4: Try to load the actual layout
            try {
                setContentView(R.layout.activity_main);
                Log.d(TAG, "Test 4: Main layout loading - OK");
                Toast.makeText(this, "✅ Main layout works! Issue is in MainActivity logic.", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Log.e(TAG, "Test 4: Main layout loading - FAILED", e);
                textView.setText(textView.getText() + "\n❌ Layout Error: " + e.getMessage());
                setContentView(textView);
            }

            Log.d(TAG, "=== DIAGNOSTIC COMPLETE ===");

        } catch (Exception e) {
            Log.e(TAG, "DIAGNOSTIC FAILED", e);
            try {
                TextView errorView = new TextView(this);
                errorView.setText("CRITICAL ERROR:\n" + e.getMessage() + "\n\nCheck logcat for details.");
                errorView.setPadding(50, 50, 50, 50);
                setContentView(errorView);
            } catch (Exception fatal) {
                Log.e(TAG, "FATAL ERROR", fatal);
            }
        }
    }
}
