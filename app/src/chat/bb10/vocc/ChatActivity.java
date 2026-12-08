package chat.bb10.vocc;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class ChatActivity extends Activity {

    private static final int BG = 0xFF0E1116;
    private static final int PANEL = 0xFF151A21;
    private static final int PANEL2 = 0xFF1B222B;
    private static final int TEXT = 0xFFE6EAF0;
    private static final int MUTED = 0xFF8B949E;
    private static final int BUBBLE_ME = 0xFF1F4E63;
    private static final int BUBBLE_OTHER = 0xFF252B33;
    private static final int REQ_IMAGE = 201;
    private static final int REQ_FILE = 202;

    private Session session;
    private String type;
    private int targetId;
    private String targetName;
    private String key;

    private TextView statusView;
    private ListView messagesList;
    private EditText input;
    private Button sendButton;
    private Button pictureButton;
    private MsgAdapter adapter;
    private boolean uploadingImage;

    private final Set<Long> shown = new HashSet<Long>();
    private final SimpleDateFormat timeFormat =
            new SimpleDateFormat("HH:mm", Locale.US);

    private long lastReadMid;
    private boolean sending;
    private boolean connected;
    private String connectionDetail;

    private MediaPlayer voicePlayer;
    private long playingVoiceMid = -1;
    private TextView voiceIconView;
    private TextView voiceTimeView;
    private String voiceTimeText = "";

    private MediaRecorder voiceRecorder;
    private boolean recordingVoice;
    private File recordingFile;
    private Button voiceButton;
    private long recordingStartedAt;
    private final Handler recordHandler = new Handler(Looper.getMainLooper());
    private final Runnable recordTicker = new Runnable() {
        public void run() {
            if (!recordingVoice) return;
            if (voiceButton != null) {
                voiceButton.setText(L.t("停止 ", "Stop ")
                        + formatDuration((int) (System.currentTimeMillis() - recordingStartedAt)));
            }
            recordHandler.postDelayed(this, 1000);
        }
    };

    private final Handler pollHandler = new Handler(Looper.getMainLooper());
    private final Runnable pollTask = new Runnable() {
        public void run() {
            if (!isFinishing()) {
                refreshLatest();
                pollHandler.postDelayed(this, 20000);
            }
        }
    };

    private final Session.Listener listener = new Session.Listener() {
        public void onMessage(Session.Message message) {
            String messageKey = message.conversationKey(session.getUid());
            if (key.equals(messageKey)) {
                append(message);
                markRead(message.mid);
            }
        }

        public void onDirectoryChanged() {
        }

        public void onConnectionChanged(boolean isConnected, String detail) {
            connected = isConnected;
            connectionDetail = detail;
            updateStatus();
        }

        public void onSessionEnded(String reason) {
            Toast.makeText(ChatActivity.this, reason, Toast.LENGTH_LONG).show();
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        type = getIntent().getStringExtra("type");
        targetId = getIntent().getIntExtra("id", 0);
        targetName = getIntent().getStringExtra("name");
        if (!"g".equals(type) && !"u".equals(type)) {
            finish();
            return;
        }
        key = ("g".equals(type) ? "g:" : "u:") + targetId;
        session = Session.get(this);
        if (targetName == null || targetName.length() == 0) {
            targetName = "g".equals(type) ? session.groupName(targetId)
                    : session.nameOf(targetId);
        }
        buildUi();
        session.startSse();
        session.clearUnread(key);
        loadHistory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        session.addListener(listener);
        session.setActiveKey(key);
        session.clearUnread(key);
        connected = session.isConnected();
        connectionDetail = null;
        updateStatus();
        pollHandler.removeCallbacks(pollTask);
        pollHandler.postDelayed(pollTask, 20000);
    }

    @Override
    protected void onPause() {
        pollHandler.removeCallbacks(pollTask);
        cancelRecording();
        stopVoice();
        session.setActiveKey(null);
        session.removeListener(listener);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        pollHandler.removeCallbacks(pollTask);
        cancelRecording();
        stopVoice();
        super.onDestroy();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(PANEL);
        top.setPadding(dp(6), dp(5), dp(12), dp(5));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(26);
        back.setTextColor(TEXT);
        back.setPadding(dp(10), 0, dp(14), 0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back);

        TextView title = new TextView(this);
        title.setText(("g".equals(type) ? "#" : "@") + targetName);
        title.setTextSize(17);
        title.setTextColor(TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        top.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView refresh = new TextView(this);
        refresh.setText(L.t("刷新", "Refresh"));
        refresh.setTextSize(11);
        refresh.setTextColor(MUTED);
        refresh.setPadding(dp(8), 0, dp(8), 0);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refreshLatest();
            }
        });
        top.addView(refresh);

        statusView = new TextView(this);
        statusView.setTextSize(11);
        statusView.setTextColor(MUTED);
        top.addView(statusView);
        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        messagesList = new ListView(this);
        messagesList.setBackgroundColor(BG);
        messagesList.setCacheColorHint(0);
        messagesList.setDivider(null);
        adapter = new MsgAdapter();
        messagesList.setAdapter(adapter);
        root.addView(messagesList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setBackgroundColor(PANEL);
        bottom.setPadding(dp(8), dp(6), dp(8), dp(6));

        input = new EditText(this);
        input.setHint(L.t("输入消息…", "Message…"));
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(PANEL2);
        inputBg.setCornerRadius(dp(8));
        input.setBackgroundDrawable(inputBg);
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    doSend();
                    return true;
                }
                return false;
            }
        });
        input.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN) {
                    doSend();
                    return true;
                }
                return false;
            }
        });
        bottom.addView(input, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        pictureButton = new Button(this);
        pictureButton.setText(L.t("图片", "Image"));
        pictureButton.setTextSize(12);
        pictureButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showImageSourceDialog();
            }
        });
        LinearLayout.LayoutParams pictureLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pictureLp.setMargins(dp(6), 0, 0, 0);
        bottom.addView(pictureButton, pictureLp);

        voiceButton = new Button(this);
        voiceButton.setText(L.t("语音", "Voice"));
        voiceButton.setTextSize(12);
        voiceButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleRecording();
            }
        });
        LinearLayout.LayoutParams voiceLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        voiceLp.setMargins(dp(6), 0, 0, 0);
        bottom.addView(voiceButton, voiceLp);

        sendButton = new Button(this);
        sendButton.setText(L.t("发送", "Send"));
        sendButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                doSend();
            }
        });
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sendLp.setMargins(dp(8), 0, 0, 0);
        bottom.addView(sendButton, sendLp);
        root.addView(bottom, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    private void updateStatus() {
        if (statusView == null) return;
        if (connected) {
            statusView.setText(L.t("在线", "Online"));
        } else {
            statusView.setText(connectionDetail == null || connectionDetail.length() == 0
                    ? L.t("连接中…", "Connecting…") : L.t("离线", "Offline"));
        }
    }

    private void loadHistory() {
        new AsyncTask<Void, Void, Object>() {
            protected Object doInBackground(Void... params) {
                try {
                    return session.fetchHistory(type, targetId, 60);
                } catch (Exception e) {
                    return e;
                }
            }

            @SuppressWarnings("unchecked")
            protected void onPostExecute(Object result) {
                if (result instanceof Exception) {
                    Toast.makeText(ChatActivity.this,
                            ((Exception) result).getMessage(), Toast.LENGTH_LONG).show();
                    return;
                }
                List<Session.Message> messages = (List<Session.Message>) result;
                adapter.set(messages);
                long maxMid = 0;
                for (int i = 0; i < messages.size(); i++) {
                    Session.Message m = messages.get(i);
                    if (m.mid > 0) shown.add(Long.valueOf(m.mid));
                    if (m.mid > maxMid) maxMid = m.mid;
                }
                scrollToBottom();
                markRead(maxMid);
            }
        }.execute();
    }

    /**
     * Fallback for BB10: some network stacks buffer SSE, so poll the newest
     * history while the chat is open. Duplicates are filtered by mid.
     */
    private void refreshLatest() {
        new AsyncTask<Void, Void, Object>() {
            protected Object doInBackground(Void... params) {
                try {
                    return session.fetchHistory(type, targetId, 50);
                } catch (Exception e) {
                    return e;
                }
            }

            @SuppressWarnings("unchecked")
            protected void onPostExecute(Object result) {
                if (isFinishing() || result instanceof Exception) return;
                List<Session.Message> messages = (List<Session.Message>) result;
                boolean added = false;
                long maxMid = 0;
                for (int i = 0; i < messages.size(); i++) {
                    Session.Message m = messages.get(i);
                    if (m.mid > 0) {
                        if (shown.contains(Long.valueOf(m.mid))) continue;
                        shown.add(Long.valueOf(m.mid));
                        if (m.mid > maxMid) maxMid = m.mid;
                    }
                    adapter.add(m);
                    added = true;
                }
                if (added) {
                    adapter.sortByMid();
                    scrollToBottom();
                    if (maxMid > 0) markRead(maxMid);
                }
            }
        }.execute();
    }

    private void doSend() {
        if (sending) return;
        final String text = input.getText().toString().trim();
        if (text.length() == 0) return;
        sending = true;
        sendButton.setEnabled(false);
        new AsyncTask<Void, Void, Object>() {
            protected Object doInBackground(Void... params) {
                try {
                    return Long.valueOf(session.sendText(type, targetId, text));
                } catch (Exception e) {
                    return e;
                }
            }

            protected void onPostExecute(Object result) {
                sending = false;
                sendButton.setEnabled(true);
                if (result instanceof Exception) {
                    Toast.makeText(ChatActivity.this,
                            ((Exception) result).getMessage(), Toast.LENGTH_LONG).show();
                    return;
                }
                long mid = ((Long) result).longValue();
                input.setText("");
                Session.Message local = new Session.Message();
                local.mid = mid;
                local.fromUid = session.getUid();
                local.createdAt = System.currentTimeMillis();
                local.detailType = "normal";
                local.contentType = "text/plain";
                local.content = text;
                if ("g".equals(type)) local.targetGid = targetId;
                else local.targetUid = targetId;
                append(local);
                markRead(mid);
            }
        }.execute();
    }

    private void showImageSourceDialog() {
        new AlertDialog.Builder(this)
                .setTitle(L.t("选择图片", "Choose image"))
                .setItems(new String[]{L.t("系统相册", "System gallery"), L.t("文件浏览", "File browser")},
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                if (which == 0) pickImage();
                                else openFileBrowser();
                            }
                        })
                .show();
    }

    private void openFileBrowser() {
        startActivityForResult(new Intent(this, FileBrowserActivity.class), REQ_FILE);
    }

    private void pickImage() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(intent, L.t("选择图片", "Choose image")), REQ_IMAGE);
        } catch (Exception e) {
            try {
                Intent pick = new Intent(Intent.ACTION_PICK,
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                startActivityForResult(pick, REQ_IMAGE);
            } catch (Exception e2) {
                Toast.makeText(this, L.t("没有可用的图片选择器", "No image picker available"), Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_IMAGE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) uploadImage(uri);
        } else if (requestCode == REQ_FILE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) uploadImage(uri);
        }
    }

    private void uploadImage(final Uri uri) {
        if (uploadingImage) return;
        uploadingImage = true;
        pictureButton.setEnabled(false);
        Toast.makeText(this, L.t("正在上传图片…", "Uploading image…"), Toast.LENGTH_SHORT).show();
        new AsyncTask<Void, Void, Object>() {
            protected Object doInBackground(Void... params) {
                try {
                    String name = displayName(uri);
                    if (name == null || name.length() == 0) name = "image.jpg";
                    String mime = getContentResolver().getType(uri);
                    if (mime == null || mime.length() == 0) mime = mimeFromName(name);
                    byte[] data = readImage(uri, 20 * 1024 * 1024);
                    int[] dimensions = imageSize(data);
                    return Long.valueOf(session.sendImage(type, targetId, name, mime,
                            data, dimensions[0], dimensions[1]));
                } catch (Exception e) {
                    return e;
                }
            }

            protected void onPostExecute(Object result) {
                uploadingImage = false;
                pictureButton.setEnabled(true);
                if (result instanceof Exception) {
                    Toast.makeText(ChatActivity.this,
                            ((Exception) result).getMessage(), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(ChatActivity.this, L.t("图片已发送", "Image sent"), Toast.LENGTH_SHORT).show();
                    refreshLatest();
                }
            }
        }.execute();
    }

    private String displayName(Uri uri) {
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        String path = uri.getPath();
        if (path != null) {
            int slash = path.lastIndexOf('/');
            if (slash >= 0 && slash + 1 < path.length()) return path.substring(slash + 1);
        }
        return "image.jpg";
    }

    private byte[] readImage(Uri uri, int maxBytes) throws IOException {
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null && uri.getPath() != null) {
                in = new FileInputStream(new File(uri.getPath()));
            }
            if (in == null) throw new IOException(L.t("无法读取图片", "Cannot read image"));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buffer)) >= 0) {
                total += n;
                if (total > maxBytes) throw new IOException(L.t("图片太大（最大 20MB）", "Image too large (max 20 MB)"));
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private int[] imageSize(byte[] data) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        return new int[]{options.outWidth, options.outHeight};
    }

    private String mimeFromName(String name) {
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".bmp")) return "image/bmp";
        return "image/jpeg";
    }

    private boolean isAudio(Session.Message message) {
        if (message == null) return false;
        if ("vocechat/audio".equals(message.contentType)) return true;
        if (!"vocechat/file".equals(message.contentType)) return false;
        String mime = message.fileMime == null ? ""
                : message.fileMime.toLowerCase(Locale.US);
        return mime.startsWith("audio/");
    }

    private void playVoice(final Session.Message message, final TextView icon,
                           final TextView timeView) {
        if (message.content == null || message.content.length() == 0) return;
        if (playingVoiceMid == message.mid && voicePlayer != null) {
            voiceIconView = icon;
            voiceTimeView = timeView;
            try {
                if (voicePlayer.isPlaying()) {
                    voicePlayer.pause();
                    icon.setText("▶");
                } else {
                    voicePlayer.start();
                    icon.setText("■");
                }
            } catch (Exception e) {
                releaseVoice();
            }
            return;
        }

        stopVoice();
        playingVoiceMid = message.mid;
        voiceIconView = icon;
        voiceTimeView = timeView;
        icon.setText("■");

        MediaPlayer player = new MediaPlayer();
        voicePlayer = player;
        player.setAudioStreamType(AudioManager.STREAM_MUSIC);
        player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            public void onPrepared(MediaPlayer mp) {
                voiceTimeText = formatDuration(mp.getDuration());
                if (voiceTimeView != null) voiceTimeView.setText(voiceTimeText);
                if (voiceIconView != null) voiceIconView.setText("■");
                try {
                    mp.start();
                } catch (Exception e) {
                    releaseVoice();
                }
            }
        });
        player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            public void onCompletion(MediaPlayer mp) {
                releaseVoice();
            }
        });
        player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            public boolean onError(MediaPlayer mp, int what, int extra) {
                Toast.makeText(ChatActivity.this,
                        L.t("无法播放此语音", "Cannot play this audio"),
                        Toast.LENGTH_LONG).show();
                releaseVoice();
                return true;
            }
        });
        try {
            player.setDataSource(ImageLoader.resourceUrl(session, message.content, false));
            player.prepareAsync();
        } catch (Exception e) {
            Toast.makeText(ChatActivity.this,
                    L.t("无法播放此语音", "Cannot play this audio"),
                    Toast.LENGTH_LONG).show();
            releaseVoice();
        }
    }

    private void stopVoice() {
        MediaPlayer player = voicePlayer;
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
        }
        releaseVoice();
    }

    private void releaseVoice() {
        MediaPlayer player = voicePlayer;
        voicePlayer = null;
        if (player != null) {
            try {
                player.reset();
            } catch (Exception ignored) {
            }
            try {
                player.release();
            } catch (Exception ignored) {
            }
        }
        if (voiceIconView != null) voiceIconView.setText("▶");
        voiceIconView = null;
        voiceTimeView = null;
        voiceTimeText = "";
        playingVoiceMid = -1;
    }

    private String formatDuration(int milliseconds) {
        int totalSeconds = Math.max(0, milliseconds) / 1000;
        return String.format(Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    private void toggleRecording() {
        if (recordingVoice) {
            stopRecordingAndSend();
        } else {
            startRecording();
        }
    }

    private void startRecording() {
        if (recordingVoice) return;
        try {
            recordingFile = new File(getCacheDir(),
                    "voice_" + System.currentTimeMillis() + ".m4a");
            MediaRecorder recorder = new MediaRecorder();
            voiceRecorder = recorder;
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioChannels(1);
            recorder.setOutputFile(recordingFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            recordingVoice = true;
            recordingStartedAt = System.currentTimeMillis();
            voiceButton.setText(L.t("停止 0:00", "Stop 0:00"));
            pictureButton.setEnabled(false);
            sendButton.setEnabled(false);
            recordHandler.post(recordTicker);
            Toast.makeText(this, L.t("录音中… 再点一次停止", "Recording… tap again to stop"),
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            releaseRecorder();
            deleteRecordingFile();
            if (voiceButton != null) voiceButton.setText(L.t("语音", "Voice"));
            if (pictureButton != null) pictureButton.setEnabled(true);
            if (sendButton != null) sendButton.setEnabled(true);
            Toast.makeText(this, L.t("无法录音", "Cannot record audio"),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void stopRecordingAndSend() {
        if (!recordingVoice) return;
        recordingVoice = false;
        recordHandler.removeCallbacks(recordTicker);

        MediaRecorder recorder = voiceRecorder;
        voiceRecorder = null;
        boolean stopped = true;
        if (recorder != null) {
            try {
                recorder.stop();
            } catch (Exception e) {
                stopped = false;
            }
            try {
                recorder.release();
            } catch (Exception ignored) {
            }
        }

        File file = recordingFile;
        recordingFile = null;
        if (voiceButton != null) voiceButton.setText(L.t("语音", "Voice"));
        if (pictureButton != null) pictureButton.setEnabled(true);
        if (sendButton != null) sendButton.setEnabled(true);

        if (!stopped || file == null || !file.exists() || file.length() < 512) {
            if (file != null) file.delete();
            Toast.makeText(this, L.t("录音太短", "Recording too short"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        uploadVoice(file);
    }

    private void cancelRecording() {
        if (!recordingVoice) {
            deleteRecordingFile();
            return;
        }
        recordingVoice = false;
        recordHandler.removeCallbacks(recordTicker);
        releaseRecorder();
        deleteRecordingFile();
        if (voiceButton != null) voiceButton.setText(L.t("语音", "Voice"));
        if (pictureButton != null) pictureButton.setEnabled(true);
        if (sendButton != null) sendButton.setEnabled(true);
    }

    private void releaseRecorder() {
        MediaRecorder recorder = voiceRecorder;
        voiceRecorder = null;
        if (recorder != null) {
            try {
                recorder.stop();
            } catch (Exception ignored) {
            }
            try {
                recorder.release();
            } catch (Exception ignored) {
            }
        }
    }

    private void deleteRecordingFile() {
        if (recordingFile != null) {
            recordingFile.delete();
            recordingFile = null;
        }
    }

    private void uploadVoice(final File file) {
        Toast.makeText(this, L.t("正在上传语音…", "Uploading voice…"),
                Toast.LENGTH_SHORT).show();
        new AsyncTask<Void, Void, Object>() {
            protected Object doInBackground(Void... params) {
                try {
                    byte[] data = readFileBytes(file, 20 * 1024 * 1024);
                    if (data.length < 512) {
                        throw new IOException(L.t("录音太短", "Recording too short"));
                    }
                    return Long.valueOf(session.sendAudio(type, targetId,
                            file.getName(), "audio/mp4", data));
                } catch (Exception e) {
                    return e;
                } finally {
                    file.delete();
                }
            }

            protected void onPostExecute(Object result) {
                if (result instanceof Exception) {
                    Toast.makeText(ChatActivity.this,
                            ((Exception) result).getMessage(), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(ChatActivity.this,
                            L.t("语音已发送", "Voice message sent"),
                            Toast.LENGTH_SHORT).show();
                    long mid = ((Long) result).longValue();
                    markRead(mid);
                    refreshLatest();
                }
            }
        }.execute();
    }

    private byte[] readFileBytes(File file, int maxBytes) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buffer)) >= 0) {
                total += n;
                if (total > maxBytes) throw new IOException(L.t("文件太大", "File too large"));
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    private void append(Session.Message message) {
        if (message.mid > 0) {
            Long id = Long.valueOf(message.mid);
            if (shown.contains(id)) return;
            shown.add(id);
        }
        adapter.add(message);
        scrollToBottom();
    }

    private void markRead(long mid) {
        if (mid > lastReadMid) {
            lastReadMid = mid;
            session.markReadAsync(type, targetId, mid);
        }
    }

    private void scrollToBottom() {
        messagesList.post(new Runnable() {
            public void run() {
                if (adapter.getCount() > 0) {
                    messagesList.setSelection(adapter.getCount() - 1);
                }
            }
        });
    }

    private String displayContent(Session.Message m) {
        String contentType = m.contentType == null ? "text/plain" : m.contentType;
        String text;
        if ("vocechat/file".equals(contentType)) {
            text = L.t("[文件] ", "[File] ") + fileLabel(m);
        } else if ("vocechat/audio".equals(contentType)) {
            text = L.t("[语音] ", "[Audio] ") + fileLabel(m);
        } else if ("vocechat/archive".equals(contentType)) {
            text = L.t("[压缩包] ", "[Archive] ") + fileLabel(m);
        } else if ("vocechat/formData".equals(contentType)) {
            text = L.t("[表单] ", "[Form] ") + fileLabel(m);
        } else {
            text = m.content == null ? "" : m.content;
        }
        text = text.replace("\r", "");
        text = text.replaceAll("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]", "");
        if ("reply".equals(m.detailType)) text = L.t("（回复）", "(reply) ") + text;
        return text;
    }

    private String fileLabel(Session.Message m) {
        String name = m.fileName;
        if (name == null || name.length() == 0) name = lastSegment(m.content);
        if (name == null) name = "";
        if (m.fileSize > 0) name = name + "  " + formatSize(m.fileSize);
        return name;
    }

    private String lastSegment(String path) {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private String formatSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB", size / 1024.0);
        }
        return String.format(Locale.US, "%.1f MB", size / (1024.0 * 1024.0));
    }

    private String formatTime(long value) {
        long ms = value <= 0 ? System.currentTimeMillis()
                : (value < 1000000000000L ? value * 1000L : value);
        return timeFormat.format(new Date(ms));
    }

    private final class MsgAdapter extends BaseAdapter {
        private final List<Session.Message> items = new ArrayList<Session.Message>();

        void set(List<Session.Message> messages) {
            items.clear();
            items.addAll(messages);
            notifyDataSetChanged();
        }

        void add(Session.Message message) {
            items.add(message);
            notifyDataSetChanged();
        }

        void sortByMid() {
            Collections.sort(items, new Comparator<Session.Message>() {
                public int compare(Session.Message a, Session.Message b) {
                    if (a.mid > 0 && b.mid > 0) {
                        return a.mid < b.mid ? -1 : (a.mid > b.mid ? 1 : 0);
                    }
                    if (a.mid == 0 && b.mid == 0) {
                        return a.createdAt < b.createdAt ? -1 : (a.createdAt > b.createdAt ? 1 : 0);
                    }
                    return a.mid == 0 ? 1 : -1;
                }
            });
            notifyDataSetChanged();
        }

        public int getCount() {
            return items.size();
        }

        public Object getItem(int position) {
            return items.get(position);
        }

        public long getItemId(int position) {
            return position;
        }

        public View getView(int position, View convertView, ViewGroup parent) {
            Session.Message m = items.get(position);
            boolean self = m.fromUid == session.getUid();

            LinearLayout row = new LinearLayout(ChatActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(self ? Gravity.RIGHT : Gravity.LEFT);
            row.setPadding(dp(10), dp(3), dp(10), dp(3));

            LinearLayout bubble = new LinearLayout(ChatActivity.this);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setPadding(dp(10), dp(7), dp(10), dp(8));
            GradientDrawable background = new GradientDrawable();
            background.setColor(self ? BUBBLE_ME : BUBBLE_OTHER);
            background.setCornerRadius(dp(12));
            bubble.setBackgroundDrawable(background);

            TextView meta = new TextView(ChatActivity.this);
            meta.setText((self ? L.t("我", "Me") : session.nameOf(m.fromUid))
                    + "  " + formatTime(m.createdAt));
            meta.setTextSize(10);
            meta.setTextColor(MUTED);
            bubble.addView(meta);

            if (isAudio(m)) {
                LinearLayout voice = new LinearLayout(ChatActivity.this);
                voice.setOrientation(LinearLayout.HORIZONTAL);
                voice.setGravity(Gravity.CENTER_VERTICAL);
                voice.setPadding(0, dp(2), 0, dp(2));

                final TextView voiceIcon = new TextView(ChatActivity.this);
                voiceIcon.setText(m.mid == playingVoiceMid && voicePlayer != null
                        && voicePlayer.isPlaying() ? "■" : "▶");
                voiceIcon.setTextSize(18);
                voiceIcon.setTextColor(TEXT);
                voiceIcon.setPadding(0, 0, dp(8), 0);
                voice.addView(voiceIcon);

                TextView voiceLabel = new TextView(ChatActivity.this);
                voiceLabel.setText(L.t("语音消息", "Voice message"));
                voiceLabel.setTextSize(15);
                voiceLabel.setTextColor(TEXT);
                voice.addView(voiceLabel);

                final TextView voiceTime = new TextView(ChatActivity.this);
                voiceTime.setText(m.mid == playingVoiceMid && voiceTimeText.length() > 0
                        ? voiceTimeText : "0:00");
                voiceTime.setTextSize(11);
                voiceTime.setTextColor(MUTED);
                voiceTime.setPadding(dp(10), 0, 0, 0);
                voice.addView(voiceTime);

                voice.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        playVoice(m, voiceIcon, voiceTime);
                    }
                });
                bubble.addView(voice);
                if (m.mid == playingVoiceMid) {
                    voiceIconView = voiceIcon;
                    voiceTimeView = voiceTime;
                }
            } else if (ImageLoader.isImage(m)) {
                int screenWidth = getResources().getDisplayMetrics().widthPixels;
                int maxWidth = (int) (screenWidth * 0.72f);
                int maxHeight = dp(260);
                int width = maxWidth;
                int height = (int) (maxWidth * 0.68f);
                if (m.fileWidth > 0 && m.fileHeight > 0) {
                    height = (int) ((float) maxWidth * m.fileHeight / m.fileWidth);
                    if (height > maxHeight) {
                        height = maxHeight;
                        width = (int) ((float) maxHeight * m.fileWidth / m.fileHeight);
                    }
                    if (height < dp(60)) height = dp(60);
                }

                FrameLayout media = new FrameLayout(ChatActivity.this);
                media.setBackgroundColor(0xFF0A0D10);

                ImageView image = new ImageView(ChatActivity.this);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setVisibility(View.INVISIBLE);
                media.addView(image, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

                TextView loading = new TextView(ChatActivity.this);
                loading.setText(L.t("图片加载中…", "Loading image…"));
                loading.setTextSize(12);
                loading.setTextColor(MUTED);
                loading.setGravity(Gravity.CENTER);
                media.addView(loading, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

                LinearLayout.LayoutParams mediaLp =
                        new LinearLayout.LayoutParams(width, height);
                mediaLp.topMargin = dp(4);
                bubble.addView(media, mediaLp);

                ImageLoader.load(session, m.content, true, image, loading, width, height);

                final String imagePath = m.content;
                final String imageName = m.fileName == null || m.fileName.length() == 0
                        ? lastSegment(m.content) : m.fileName;
                media.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Intent intent = new Intent(ChatActivity.this, ImageActivity.class);
                        intent.putExtra("path", imagePath);
                        intent.putExtra("name", imageName);
                        startActivity(intent);
                    }
                });

                String caption = fileLabel(m);
                if (caption.length() > 0) {
                    TextView captionView = new TextView(ChatActivity.this);
                    captionView.setText(caption);
                    captionView.setTextSize(10);
                    captionView.setTextColor(MUTED);
                    captionView.setSingleLine(true);
                    captionView.setPadding(0, dp(4), 0, 0);
                    bubble.addView(captionView);
                }
            } else {
                TextView body = new TextView(ChatActivity.this);
                body.setText(displayContent(m));
                body.setTextSize(15);
                body.setTextColor(TEXT);
                body.setTextIsSelectable(true);
                int maxWidth = (int) (getResources().getDisplayMetrics().widthPixels * 0.82f);
                body.setMaxWidth(maxWidth);
                bubble.addView(body);
            }

            row.addView(bubble, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            return row;
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
