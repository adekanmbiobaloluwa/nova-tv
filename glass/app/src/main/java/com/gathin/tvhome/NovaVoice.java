package com.gathin.tvhome;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import java.util.ArrayList;
import java.util.function.Consumer;

/** Nova's ears and voice. Uses the TV's own speech services, so what works depends on the TV. */
final class NovaVoice {
    static final int MIC_REQUEST = 71;
    static final int DIALOG_REQUEST = 72;

    private final Activity activity;
    private final NovaStage stage;
    private final Consumer<String> onHeard;
    private final TextToSpeech speech;
    private boolean speechReady;
    private SpeechRecognizer ears;

    NovaVoice(Activity activity, NovaStage stage, Consumer<String> onHeard) {
        this.activity = activity;
        this.stage = stage;
        this.onHeard = onHeard;
        speech = new TextToSpeech(activity, status -> speechReady = status == TextToSpeech.SUCCESS);
    }

    void say(String words) {
        if (speechReady) speech.speak(words, TextToSpeech.QUEUE_FLUSH, null, "nova");
    }

    boolean isSpeaking() {
        return speechReady && speech.isSpeaking();
    }

    void quiet() {
        if (speechReady) speech.stop();
    }

    void listen() {
        quiet();
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC_REQUEST);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            dialog("no recognizer");
            return;
        }
        stopListening();
        stage.show("", "Listening...");
        stage.level(0.35f);
        ears = SpeechRecognizer.createSpeechRecognizer(activity);
        ears.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onRmsChanged(float db) {
                stage.level(0.2f + db / 12f);
            }

            @Override
            public void onPartialResults(Bundle b) {
                String words = first(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
                if (!words.isEmpty()) stage.show(words, "Listening...");
            }

            @Override
            public void onResults(Bundle b) {
                String words = first(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
                stopListening();
                if (words.isEmpty()) stage.show("", "I did not catch that. Press OK to try again.");
                else onHeard.accept(words);
            }

            @Override
            public void onError(int error) {
                stopListening();
                stage.level(0.15f);
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    stage.show("", "I did not hear you. Press OK to try again.");
                } else {
                    dialog("error " + error);
                }
            }

            @Override public void onReadyForSpeech(Bundle b) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { stage.level(0.2f); }
            @Override public void onEvent(int type, Bundle b) { }
        });
        ears.startListening(request().putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true));
    }

    /** The system's own voice box, for TVs that will not let the app listen by itself. */
    private void dialog(String why) {
        try {
            activity.startActivityForResult(request(), DIALOG_REQUEST);
        } catch (RuntimeException e) {
            stage.show("", "This TV will not let me listen (" + why + "). Ask me from your iPhone.");
        }
    }

    static String first(ArrayList<String> words) {
        return words == null || words.isEmpty() ? "" : words.get(0);
    }

    private static Intent request() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
    }

    void stopListening() {
        if (ears != null) {
            ears.destroy();
            ears = null;
        }
    }
}
