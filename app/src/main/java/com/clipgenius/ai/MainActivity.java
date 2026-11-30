
package com.clipgenius.ai;

import android.app.Activity;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;
import android.content.ContentValues;
import android.content.Intent;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.widget.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileDescriptor;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int PICK_VIDEO = 1001;
    private static final long CHUNK_DURATION_US = 30_000_000L;

    private static final String WORKER_URL =
            "https://clipgenius-ai.nikhilm-82686.workers.dev";

    private Uri selectedUri;
    private long durationMs = 0;

    private TextureView videoTextureView;
    private MediaPlayer previewPlayer;
    private Surface previewSurface;
    private boolean previewPrepared = false;
    private boolean previewWasPlaying = false;
    private TextView status;
    private Spinner durationSpinner;

    private Button exportButton;
    private Button transcribeButton;
    private Button analyzeButton;

    private EditText transcriptInput;
    private EditText youtubeUrlInput;

    private TextView aiResults;
    private LinearLayout clipList;
    private JSONArray suggestedClips = new JSONArray();

    private final Handler mainHandler =
            new Handler(Looper.getMainLooper());

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        buildScreen();
    }

    private int dp(float value) {
        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private void buildScreen() {

        int bg = 0xFF10111A;
        int white = 0xFFF7F7FB;
        int muted = 0xFFB7B9C8;

        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(20));
        root.setBackgroundColor(bg);

        TextView brand = text("✂  ClipGenius AI", 25, white);
        brand.setTypeface(null, 1);
        root.addView(brand);

        TextView subtitle =
                text("Turn long videos into short clips", 14, muted);

        LinearLayout.LayoutParams subParams =
                new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = dp(6);
        root.addView(subtitle, subParams);

        Button choose = new Button(this);
        choose.setText("＋  Choose video");

        LinearLayout.LayoutParams chooseParams =
                new LinearLayout.LayoutParams(-1, dp(54));
        chooseParams.topMargin = dp(24);

        root.addView(choose, chooseParams);
        choose.setOnClickListener(v -> pickVideo());

        TextView youtubeHeading =
                text("YouTube Video Link", 18, white);

        LinearLayout.LayoutParams youtubeHeadingParams =
                new LinearLayout.LayoutParams(-1, -2);
        youtubeHeadingParams.topMargin = dp(22);

        root.addView(youtubeHeading, youtubeHeadingParams);

        youtubeUrlInput = new EditText(this);
        youtubeUrlInput.setHint("Paste YouTube video URL here...");
        youtubeUrlInput.setSingleLine(true);
        youtubeUrlInput.setTextColor(white);
        youtubeUrlInput.setHintTextColor(muted);

        root.addView(
                youtubeUrlInput,
                new LinearLayout.LayoutParams(-1, -2)
        );

        Button youtubeCheckButton = new Button(this);
        youtubeCheckButton.setText("Check YouTube Link");

        root.addView(
                youtubeCheckButton,
                new LinearLayout.LayoutParams(-1, dp(50))
        );

        youtubeCheckButton.setOnClickListener(v -> checkYoutubeLink());

        videoTextureView = new TextureView(this);
        videoTextureView.setBackgroundColor(0xFF000000);
        videoTextureView.setSurfaceTextureListener(
                new TextureView.SurfaceTextureListener() {
                    @Override
                    public void onSurfaceTextureAvailable(
                            SurfaceTexture texture, int width, int height) {
                        if (previewSurface != null) {
                            previewSurface.release();
                        }
                        previewSurface = new Surface(texture);
                        preparePreviewPlayer();
                    }

                    @Override
                    public void onSurfaceTextureSizeChanged(
                            SurfaceTexture texture, int width, int height) {
                    }

                    @Override
                    public boolean onSurfaceTextureDestroyed(
                            SurfaceTexture texture) {
                        releasePreviewPlayer();
                        if (previewSurface != null) {
                            previewSurface.release();
                            previewSurface = null;
                        }
                        return true;
                    }

                    @Override
                    public void onSurfaceTextureUpdated(SurfaceTexture texture) {
                    }
                }
        );

        LinearLayout.LayoutParams videoParams =
                new LinearLayout.LayoutParams(-1, dp(210));
        videoParams.topMargin = dp(16);
        root.addView(videoTextureView, videoParams);

        TextView aiHeading =
                text("✨ AI Clip Detection", 18, white);

        LinearLayout.LayoutParams aiHeadingParams =
                new LinearLayout.LayoutParams(-1, -2);
        aiHeadingParams.topMargin = dp(20);

        root.addView(aiHeading, aiHeadingParams);

        transcriptInput = new EditText(this);
        transcriptInput.setHint(
                "Your Hindi or English transcript will appear here..."
        );
        transcriptInput.setTextColor(white);
        transcriptInput.setHintTextColor(muted);
        transcriptInput.setMinLines(4);
        transcriptInput.setGravity(Gravity.TOP);
        transcriptInput.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT |
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        );

        LinearLayout.LayoutParams transcriptParams =
                new LinearLayout.LayoutParams(-1, -2);
        transcriptParams.topMargin = dp(10);

        root.addView(transcriptInput, transcriptParams);

        transcribeButton = new Button(this);
        transcribeButton.setText("Transcribe Video");
        transcribeButton.setEnabled(false);

        LinearLayout.LayoutParams transcribeParams =
                new LinearLayout.LayoutParams(-1, dp(50));
        transcribeParams.topMargin = dp(10);

        root.addView(transcribeButton, transcribeParams);

        transcribeButton.setOnClickListener(v -> transcribeVideo());

        analyzeButton = new Button(this);
        analyzeButton.setText("Analyze with AI");

        LinearLayout.LayoutParams analyzeParams =
                new LinearLayout.LayoutParams(-1, dp(50));
        analyzeParams.topMargin = dp(10);

        root.addView(analyzeButton, analyzeParams);

        analyzeButton.setOnClickListener(v -> analyzeTranscript());

        aiResults = text(
                "AI clip suggestions will appear here.",
                14,
                muted
        );

        LinearLayout.LayoutParams resultsParams =
                new LinearLayout.LayoutParams(-1, -2);
        resultsParams.topMargin = dp(12);

        root.addView(aiResults, resultsParams);

        clipList = new LinearLayout(this);
        clipList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clipListParams =
                new LinearLayout.LayoutParams(-1, -2);
        clipListParams.topMargin = dp(8);
        root.addView(clipList, clipListParams);

        TextView durationLabel = text("Manual clip duration", 16, white);

        LinearLayout.LayoutParams labelParams =
                new LinearLayout.LayoutParams(-1, -2);
        labelParams.topMargin = dp(22);

        root.addView(durationLabel, labelParams);

        durationSpinner = new Spinner(this);

        String[] durations = {
                "15 seconds",
                "30 seconds",
                "45 seconds",
                "60 seconds"
        };

        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        durations
                );

        durationSpinner.setAdapter(adapter);
        durationSpinner.setSelection(1);

        root.addView(durationSpinner);

        TextView note = text(
                "AI suggestions with reliable timestamps can be exported below. "
                        + "Manual export remains available as a fallback.",
                13,
                muted
        );

        LinearLayout.LayoutParams noteParams =
                new LinearLayout.LayoutParams(-1, -2);
        noteParams.topMargin = dp(16);

        root.addView(note, noteParams);

        exportButton = new Button(this);
        exportButton.setText("Export MP4 clip");
        exportButton.setEnabled(false);

        LinearLayout.LayoutParams exportParams =
                new LinearLayout.LayoutParams(-1, dp(54));
        exportParams.topMargin = dp(22);

        root.addView(exportButton, exportParams);

        exportButton.setOnClickListener(v -> exportClip());

        status = text("Choose a video to get started.", 13, muted);

        LinearLayout.LayoutParams statusParams =
                new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(18);

        root.addView(status, statusParams);

        scrollView.addView(root);
        setContentView(scrollView);
    }

    // =====================================
    // YOUTUBE LINK CHECK
    // =====================================

    private void checkYoutubeLink() {

        String link = youtubeUrlInput.getText().toString().trim();

        if (link.isEmpty()) {
            youtubeUrlInput.setError("Please paste a YouTube link.");
            return;
        }

        try {
            Uri uri = Uri.parse(link);
            String host = uri.getHost();
            String scheme = uri.getScheme();

            boolean valid = host != null &&
                    (
                            host.equalsIgnoreCase("youtu.be") ||
                            host.equalsIgnoreCase("youtube.com") ||
                            host.endsWith(".youtube.com")
                    );

            if (valid &&
                    scheme != null &&
                    (
                            scheme.equalsIgnoreCase("https") ||
                            scheme.equalsIgnoreCase("http")
                    )) {

                status.setText(
                        "YouTube link format is valid. "
                                + "Import your authorized video file "
                                + "using Choose video."
                );

            } else {
                youtubeUrlInput.setError(
                        "Please enter a valid YouTube URL."
                );
            }

        } catch (Exception e) {
            youtubeUrlInput.setError("Invalid YouTube URL.");
        }
    }

    // =====================================
    // VIDEO SELECTION
    // =====================================

    private void pickVideo() {

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");

        intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION |
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        );

        startActivityForResult(intent, PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != PICK_VIDEO ||
                resultCode != RESULT_OK ||
                data == null ||
                data.getData() == null) {
            return;
        }

        selectedUri = data.getData();
        durationMs = 0;

        try {
            getContentResolver().takePersistableUriPermission(
                    selectedUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
        } catch (Exception ignored) {
        }

        exportButton.setEnabled(false);
        transcribeButton.setEnabled(false);
        status.setText("Loading video...");

        releasePreviewPlayer();
        previewWasPlaying = false;

        if (videoTextureView != null && videoTextureView.isAvailable()
                && previewSurface != null) {
            preparePreviewPlayer();
        } else {
            status.setText("Video selected. Preparing preview...");
        }
    }


    private void preparePreviewPlayer() {
        if (selectedUri == null || previewSurface == null) {
            return;
        }

        releasePreviewPlayer();

        try {
            MediaPlayer player = new MediaPlayer();
            previewPlayer = player;
            player.setSurface(previewSurface);
            player.setVolume(1.0f, 1.0f);

            player.setOnPreparedListener(mp -> {
                if (previewPlayer != mp) return;

                previewPrepared = true;
                durationMs = mp.getDuration();

                if (durationMs > 0) {
                    status.setText("Video ready · " + formatTime(durationMs));
                    exportButton.setEnabled(true);
                    transcribeButton.setEnabled(true);
                } else {
                    status.setText(
                            "Video loaded, but duration could not be read."
                    );
                    exportButton.setEnabled(false);
                    transcribeButton.setEnabled(false);
                }
                mp.start();
            });

            player.setOnErrorListener((mp, what, extra) -> {
                if (previewPlayer == mp) {
                    releasePreviewPlayer();
                    durationMs = 0;
                    exportButton.setEnabled(false);
                    transcribeButton.setEnabled(false);
                    status.setText(
                            "Video playback failed. Try a standard MP4 video."
                    );
                }
                return true;
            });

            player.setDataSource(this, selectedUri);
            player.prepareAsync();

        } catch (Exception e) {
            releasePreviewPlayer();
            durationMs = 0;
            exportButton.setEnabled(false);
            transcribeButton.setEnabled(false);
            status.setText("Could not load video: " + e.getMessage());
        }
    }

    private void releasePreviewPlayer() {
        previewPrepared = false;
        if (previewPlayer != null) {
            try {
                previewPlayer.setOnPreparedListener(null);
                previewPlayer.setOnErrorListener(null);
                previewPlayer.reset();
                previewPlayer.release();
            } catch (Exception ignored) {
            }
            previewPlayer = null;
        }
    }

    @Override
    protected void onPause() {
        if (previewPlayer != null && previewPrepared) {
            try {
                previewWasPlaying = previewPlayer.isPlaying();
                if (previewWasPlaying) previewPlayer.pause();
            } catch (Exception ignored) {
                previewWasPlaying = false;
            }
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (previewWasPlaying && previewPlayer != null && previewPrepared) {
            try {
                previewPlayer.start();
            } catch (Exception ignored) {
            }
        }
        previewWasPlaying = false;
    }

    @Override
    protected void onDestroy() {
        releasePreviewPlayer();
        if (previewSurface != null) {
            previewSurface.release();
            previewSurface = null;
        }
        super.onDestroy();
    }

    private String formatTime(long ms) {

        long seconds = ms / 1000;

        return String.format(
                Locale.US,
                "%02d:%02d",
                seconds / 60,
                seconds % 60
        );
    }

    // =====================================
    // AUTOMATIC VIDEO TRANSCRIPTION
    // =====================================

    private void transcribeVideo() {

        if (selectedUri == null) {
            status.setText("Please choose a video first.");
            return;
        }

        if (durationMs <= 0) {
            status.setText("Video duration could not be read.");
            return;
        }

        transcribeButton.setEnabled(false);
        analyzeButton.setEnabled(false);

        transcriptInput.setText("");
        aiResults.setText("Waiting for transcription...");

        status.setText("Preparing video audio...");

        new Thread(() -> {

            StringBuilder fullTranscript = new StringBuilder();

            try {

                long totalUs = durationMs * 1000L;

                int totalChunks = (int) (
                        (totalUs + CHUNK_DURATION_US - 1)
                                / CHUNK_DURATION_US
                );

                for (int i = 0; i < totalChunks; i++) {

                    long startUs = i * CHUNK_DURATION_US;

                    long endUs = Math.min(
                            totalUs,
                            startUs + CHUNK_DURATION_US
                    );

                    final int part = i + 1;
                    final int total = totalChunks;

                    mainHandler.post(() ->
                            status.setText(
                                    "Processing audio part "
                                            + part + " of " + total
                            )
                    );

                    File audioFile = extractAudioChunk(
                            startUs,
                            endUs
                    );
                    if (audioFile == null) {
                        throw new Exception("Audio extraction failed for part " + part + " of " + totalChunks + ". No transcript was produced for this part.");
                    } else {
                        final String msg = "Part " + part + " extracted: " + audioFile.length() + " bytes";
                        mainHandler.post(() -> status.setText(msg));
                        android.util.Log.d("ClipGeniusAI", msg);
                    }

                    try {

                        String transcript =
                                sendAudioToWorker(audioFile, startUs);

                        if (!transcript.trim().isEmpty()) {

                            if (fullTranscript.length() > 0) {
                                fullTranscript.append("\n");
                            }

                            fullTranscript.append(transcript.trim());
                        }

                    } finally {
                        if (audioFile.exists()) {
                            audioFile.delete();
                        }
                    }
                }

                String finalText = fullTranscript.toString().trim();
                if (finalText.isEmpty()) {
                    throw new Exception("No speech was transcribed from any audio part.");
                }

                mainHandler.post(() -> {

                    transcriptInput.setText(finalText);

                    if (finalText.isEmpty()) {

                        status.setText(
                                "No speech detected in this video."
                        );

                    } else {

                        status.setText(
                                "Transcription complete. "
                                        + "Now press Analyze with AI."
                        );
                    }

                    transcribeButton.setEnabled(true);
                    analyzeButton.setEnabled(true);
                });

            } catch (Exception e) {

                String error = e.getMessage() == null
                        ? "Unknown error"
                        : e.getMessage();

                mainHandler.post(() -> {

                    status.setText(
                            "Transcription failed: " + error
                    );

                    transcribeButton.setEnabled(true);
                    analyzeButton.setEnabled(true);
                });
            }

        }).start();
    }

    // =====================================
    // EXTRACT AUDIO CHUNK FROM VIDEO
    // =====================================

    private File extractAudioChunk(
            long startUs,
            long endUs
    ) throws Exception {

        MediaExtractor extractor = new MediaExtractor();

        MediaMuxer muxer = null;
        boolean muxerStarted = false;

        File outputFile = File.createTempFile(
                "clipgen_audio_",
                ".m4a",
                getCacheDir()
        );

        try {

            extractor.setDataSource(
                    this,
                    selectedUri,
                    null
            );

            int audioTrack = -1;
            MediaFormat audioFormat = null;

            for (int i = 0; i < extractor.getTrackCount(); i++) {

                MediaFormat format = extractor.getTrackFormat(i);

                String mime = format.getString(
                        MediaFormat.KEY_MIME
                );

                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    audioFormat = format;
                    break;
                }
            }

            if (audioTrack < 0 || audioFormat == null) {
                throw new Exception(
                        "No audio track found in this video."
                );
            }

            muxer = new MediaMuxer(
                    outputFile.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            );

            int outputTrack = muxer.addTrack(audioFormat);

            muxer.start();
            muxerStarted = true;

            extractor.selectTrack(audioTrack);

            if (startUs > 0) {
                extractor.seekTo(
                        startUs,
                        MediaExtractor.SEEK_TO_PREVIOUS_SYNC
                );
            }

            ByteBuffer buffer = ByteBuffer.allocate(
                    4 * 1024 * 1024
            );

            android.media.MediaCodec.BufferInfo info =
                    new android.media.MediaCodec.BufferInfo();

            int sampleCount = 0;

            while (true) {

                int currentTrack = extractor.getSampleTrackIndex();

                if (currentTrack < 0) {
                    break;
                }

                long sampleTime = extractor.getSampleTime();

                if (sampleTime < 0 || sampleTime >= endUs) {
                    break;
                }

                if (sampleTime < startUs) {
                    if (!extractor.advance()) {
                        break;
                    }
                    continue;
                }

                buffer.clear();

                int size = extractor.readSampleData(buffer, 0);

                if (size < 0) {
                    break;
                }

                info.offset = 0;
                info.size = size;
                info.presentationTimeUs = sampleTime - startUs;
                info.flags = extractor.getSampleFlags();

                muxer.writeSampleData(
                        outputTrack,
                        buffer,
                        info
                );

                sampleCount++;

                if (!extractor.advance()) {
                    break;
                }
            }

            if (sampleCount == 0) {
                int debugTrack = extractor.getSampleTrackIndex();
                long debugTime = extractor.getSampleTime();
                outputFile.delete();
                throw new Exception(
                        "No audio samples in chunk. Start=" + startUs
                        + ", End=" + endUs
                        + ", AudioTrack=" + audioTrack
                        + ", CurrentTrack=" + debugTrack
                        + ", SampleTime=" + debugTime
                        + ", DurationMs=" + durationMs
                );
            }

            muxer.stop();
            muxerStarted = false;

            muxer.release();
            muxer = null;

            return outputFile;

        } catch (Exception e) {

            if (outputFile.exists()) {
                outputFile.delete();
            }

            throw e;

        } finally {

            if (muxer != null) {

                if (muxerStarted) {
                    try {
                        muxer.stop();
                    } catch (Exception ignored) {
                    }
                }

                try {
                    muxer.release();
                } catch (Exception ignored) {
                }
            }

            extractor.release();
        }
    }

    // =====================================
    // SEND AUDIO TO CLOUDFLARE WORKER
    // =====================================

    private String sendAudioToWorker(File audioFile, long chunkStartUs)
            throws Exception {

        ByteArrayOutputStream byteStream =
                new ByteArrayOutputStream();

        try (FileInputStream fileInput =
                     new FileInputStream(audioFile)) {

            byte[] buffer = new byte[8192];

            int count;

            while ((count = fileInput.read(buffer)) != -1) {
                byteStream.write(buffer, 0, count);
            }
        }

        byte[] audioBytes = byteStream.toByteArray();

        String base64Audio = Base64.encodeToString(
                audioBytes,
                Base64.NO_WRAP
        );

        HttpURLConnection conn = null;

        try {

            URL url = new URL(
                    WORKER_URL + "/transcribe"
            );

            conn = (HttpURLConnection) url.openConnection();

            conn.setRequestMethod("POST");
            conn.setConnectTimeout(30000);
            conn.setReadTimeout(120000);
            conn.setDoOutput(true);

            conn.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=UTF-8"
            );

            JSONObject payload = new JSONObject();
            payload.put("audio", base64Audio);

            byte[] requestBytes = payload.toString().getBytes(
                    StandardCharsets.UTF_8
            );

            try (OutputStream os = conn.getOutputStream()) {
                os.write(requestBytes);
            }

            int code = conn.getResponseCode();

            InputStream stream = code >= 200 && code < 300
                    ? conn.getInputStream()
                    : conn.getErrorStream();

            if (stream == null) {
                throw new Exception(
                        "Server returned HTTP " + code
                );
            }

            StringBuilder responseText = new StringBuilder();

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                            stream,
                            StandardCharsets.UTF_8
                    )
            )) {

                String line;

                while ((line = reader.readLine()) != null) {
                    responseText.append(line);
                }
            }

            JSONObject response = new JSONObject(
                    responseText.toString()
            );

            if (code < 200 || code >= 300) {
                throw new Exception(
                        response.optString(
                                "details",
                                response.optString(
                                        "error",
                                        "Server error " + code
                                )
                        )
                );
            }

            if (!response.optBoolean("success", false)) {
                throw new Exception(
                        response.optString(
                                "error",
                                "Transcription failed"
                        )
                );
            }

            String plainText = response.optString("text", "").trim();
            JSONArray segments = response.optJSONArray("segments");
            StringBuilder timestamped = new StringBuilder();

            if (segments != null && segments.length() > 0) {
                for (int i = 0; i < segments.length(); i++) {
                    JSONObject segment = segments.optJSONObject(i);
                    if (segment == null) continue;
                    String segmentText = segment.optString("text", "").trim();
                    if (segmentText.isEmpty()) continue;
                    double relativeSeconds = segment.optDouble("start", 0.0);
                    long absoluteSeconds = chunkStartUs / 1_000_000L
                            + Math.max(0L, (long) relativeSeconds);
                    timestamped.append("[")
                            .append(formatTimestamp(absoluteSeconds))
                            .append("] ")
                            .append(segmentText)
                            .append("\n");
                }
            }

            if (timestamped.length() > 0) {
                return timestamped.toString().trim();
            }

            if (!plainText.isEmpty()) {
                return "[" + formatTimestamp(chunkStartUs / 1_000_000L)
                        + "] " + plainText;
            }
            return "";

        } finally {

            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private String formatTimestamp(long seconds) {
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, secs);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, secs);
    }

    // =====================================
    // AI CLIP ANALYSIS
    // =====================================

    private void analyzeTranscript() {

        String transcript = transcriptInput
                .getText()
                .toString()
                .trim();

        if (transcript.length() < 20) {

            transcriptInput.setError(
                    "Please enter at least 20 characters."
            );

            return;
        }

        analyzeButton.setEnabled(false);
        aiResults.setText("AI is analyzing your transcript...");

        new Thread(() -> {

            HttpURLConnection conn = null;

            try {

                URL url = new URL(
                        WORKER_URL + "/analyze"
                );

                conn = (HttpURLConnection) url.openConnection();

                conn.setRequestMethod("POST");
                conn.setConnectTimeout(30000);
                conn.setReadTimeout(180000);
                conn.setDoOutput(true);

                conn.setRequestProperty(
                        "Content-Type",
                        "application/json; charset=UTF-8"
                );

                JSONObject payload = new JSONObject();
                payload.put("transcript", transcript);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(
                            payload.toString().getBytes(
                                    StandardCharsets.UTF_8
                            )
                    );
                }

                int code = conn.getResponseCode();

                InputStream stream = code >= 200 && code < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream();

                if (stream == null) {
                    throw new Exception(
                            "Server returned HTTP " + code
                    );
                }

                StringBuilder responseText = new StringBuilder();

                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(
                                stream,
                                StandardCharsets.UTF_8
                        )
                )) {

                    String line;

                    while ((line = reader.readLine()) != null) {
                        responseText.append(line);
                    }
                }

                if (code < 200 || code >= 300) {
                    throw new Exception(
                            "Server error: " + responseText
                    );
                }

                JSONObject response = new JSONObject(
                        responseText.toString()
                );

                if (!response.optBoolean("success", false)) {
                    throw new Exception(
                            response.optString(
                                    "error",
                                    "AI analysis failed"
                            )
                    );
                }

                JSONArray clips = response.getJSONArray("clips");
                JSONArray validClips = new JSONArray();
                StringBuilder result = new StringBuilder();

                for (int i = 0; i < clips.length(); i++) {
                    JSONObject clip = clips.optJSONObject(i);
                    if (clip == null) continue;
                    double start = clip.optDouble("start_seconds", -1);
                    double end = clip.optDouble("end_seconds", -1);
                    if (start < 0 || end <= start) continue;
                    validClips.put(clip);
                    result.append("Clip ").append(validClips.length())
                            .append(": ").append(clip.optString("title"))
                            .append(" ( ").append(formatTimestamp((long) start))
                            .append(" - ").append(formatTimestamp((long) end))
                            .append(" )\n");
                }

                String finalResult = validClips.length() == 0
                        ? "AI analysis finished, but no reliable timestamped clips were found. Check that Whisper returned timestamp segments."
                        : "Found " + validClips.length() + " timestamped clip(s). Tap Export on a clip below.";

                mainHandler.post(() -> {
                    suggestedClips = validClips;
                    aiResults.setText(finalResult);
                    clipList.removeAllViews();
                    for (int i = 0; i < validClips.length(); i++) {
                        JSONObject clip = validClips.optJSONObject(i);
                        if (clip == null) continue;
                        final int clipIndex = i;
                        double start = clip.optDouble("start_seconds", 0);
                        double end = clip.optDouble("end_seconds", 0);
                        String title = clip.optString("title", "Suggested clip");
                        String detail = title + " · " + formatTimestamp((long) start)
                                + "–" + formatTimestamp((long) end)
                                + " · Score " + clip.optInt("score") + "/100";
                        Button exportSuggested = new Button(this);
                        exportSuggested.setText("Export: " + detail);
                        exportSuggested.setOnClickListener(v -> exportSuggestedClip(clipIndex));
                        clipList.addView(exportSuggested,
                                new LinearLayout.LayoutParams(-1, -2));
                    }
                    analyzeButton.setEnabled(true);
                    status.setText("AI analysis complete.");
                });

            } catch (Exception e) {

                String error = "AI error: " + e.getMessage();

                mainHandler.post(() -> {

                    aiResults.setText(error);
                    analyzeButton.setEnabled(true);
                });

            } finally {

                if (conn != null) {
                    conn.disconnect();
                }
            }

        }).start();
    }

    // =====================================
    // VIDEO EXPORT
    // =====================================

    private void exportSuggestedClip(int index) {
        if (selectedUri == null || index < 0 || index >= suggestedClips.length()) return;
        JSONObject clip = suggestedClips.optJSONObject(index);
        if (clip == null) return;
        double startSeconds = clip.optDouble("start_seconds", -1);
        double endSeconds = clip.optDouble("end_seconds", -1);
        if (startSeconds < 0 || endSeconds <= startSeconds) {
            status.setText("This suggestion has no valid timestamps.");
            return;
        }
        long startUs = (long) (startSeconds * 1_000_000L);
        long endUs = Math.min(durationMs * 1000L,
                (long) (endSeconds * 1_000_000L));
        if (endUs <= startUs) {
            status.setText("Suggested clip range is outside this video.");
            return;
        }
        status.setText("Exporting suggested clip...");
        new Thread(() -> {
            String message;
            try {
                exportVideoSegment(startUs, endUs);
                message = "Saved suggested clip to Movies/ClipGeniusAI";
            } catch (Exception e) {
                message = "Export failed: " + e.getMessage();
            }
            final String finalMessage = message;
            mainHandler.post(() -> status.setText(finalMessage));
        }).start();
    }

    private void exportClip() {

        if (selectedUri == null) {
            return;
        }

        int[] seconds = {15, 30, 45, 60};

        final int requested =
                seconds[durationSpinner.getSelectedItemPosition()];

        final long endUs = Math.min(
                durationMs,
                requested * 1000L
        ) * 1000L;

        if (endUs <= 0) {

            status.setText(
                    "Video duration could not be read."
            );

            return;
        }

        exportButton.setEnabled(false);
        status.setText("Exporting... keep the app open.");

        new Thread(() -> {

            String result;

            try {

                exportVideoSegment(0, endUs);

                result = "Saved to Movies/ClipGeniusAI";

            } catch (Exception e) {

                result = "Export failed: " + e.getMessage();
            }

            final String message = result;

            mainHandler.post(() -> {

                status.setText(message);
                exportButton.setEnabled(true);
            });

        }).start();
    }

    // =====================================
    // EXPORT A VIDEO SEGMENT
    // =====================================

    private void exportVideoSegment(long startUs, long endUs)
            throws Exception {

        MediaExtractor extractor = new MediaExtractor();

        extractor.setDataSource(
                this,
                selectedUri,
                null
        );

        ArrayList<Integer> sourceTracks = new ArrayList<>();

        for (int i = 0; i < extractor.getTrackCount(); i++) {

            MediaFormat format = extractor.getTrackFormat(i);

            String mime = format.getString(
                    MediaFormat.KEY_MIME
            );

            if (mime != null &&
                    (
                            mime.startsWith("video/") ||
                            mime.startsWith("audio/")
                    )) {

                sourceTracks.add(i);
            }
        }

        if (sourceTracks.isEmpty()) {

            extractor.release();

            throw new Exception(
                    "No audio or video tracks found."
            );
        }

        ContentValues values = new ContentValues();

        values.put(
                MediaStore.Video.Media.DISPLAY_NAME,
                "ClipGenius_" + System.currentTimeMillis() + ".mp4"
        );

        values.put(
                MediaStore.Video.Media.MIME_TYPE,
                "video/mp4"
        );

        if (Build.VERSION.SDK_INT >= 29) {

            values.put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "Movies/ClipGeniusAI"
            );

            values.put(
                    MediaStore.Video.Media.IS_PENDING,
                    1
            );
        }

        Uri outputUri = getContentResolver().insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                values
        );

        if (outputUri == null) {

            extractor.release();

            throw new Exception(
                    "Could not create output file."
            );
        }

        MediaMuxer muxer = null;

        try (android.os.ParcelFileDescriptor pfd =
                     getContentResolver().openFileDescriptor(
                             outputUri,
                             "w"
                     )) {

            if (pfd == null) {
                throw new Exception(
                        "Could not open output file."
                );
            }

            FileDescriptor fd = pfd.getFileDescriptor();

            muxer = new MediaMuxer(
                    fd,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            );

            int[] trackMap = new int[extractor.getTrackCount()];

            for (int i = 0; i < trackMap.length; i++) {
                trackMap[i] = -1;
            }

            for (int sourceTrack : sourceTracks) {

                int out = muxer.addTrack(
                        extractor.getTrackFormat(sourceTrack)
                );

                trackMap[sourceTrack] = out;
                extractor.selectTrack(sourceTrack);
            }

            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
            long firstSampleTimeUs = extractor.getSampleTime();
            long actualStartUs = firstSampleTimeUs >= 0
                    ? firstSampleTimeUs
                    : startUs;

            muxer.start();

            ByteBuffer buffer = ByteBuffer.allocate(
                    4 * 1024 * 1024
            );

            android.media.MediaCodec.BufferInfo info =
                    new android.media.MediaCodec.BufferInfo();

            while (true) {

                int track = extractor.getSampleTrackIndex();

                if (track < 0) {
                    break;
                }

                long time = extractor.getSampleTime();

                if (time < 0 || time >= endUs) {
                    break;
                }
                if (time < actualStartUs) {
                    if (!extractor.advance()) break;
                    continue;
                }

                buffer.clear();

                int size = extractor.readSampleData(buffer, 0);

                if (size < 0) {
                    break;
                }

                info.offset = 0;
                info.size = size;
                info.presentationTimeUs = time - actualStartUs;
                info.flags = extractor.getSampleFlags();

                muxer.writeSampleData(
                        trackMap[track],
                        buffer,
                        info
                );

                if (!extractor.advance()) {
                    break;
                }
            }

            muxer.stop();
            muxer.release();
            muxer = null;

        } finally {

            if (muxer != null) {

                try {
                    muxer.stop();
                } catch (Exception ignored) {
                }

                try {
                    muxer.release();
                } catch (Exception ignored) {
                }
            }

            extractor.release();
        }

        if (Build.VERSION.SDK_INT >= 29) {

            ContentValues done = new ContentValues();

            done.put(
                    MediaStore.Video.Media.IS_PENDING,
                    0
            );

            getContentResolver().update(
                    outputUri,
                    done,
                    null,
                    null
            );
        }
    }
}

