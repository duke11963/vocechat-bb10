package chat.bb10.vocc;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Minimal on-device image browser. Used when the BB10 Android runtime has no
 * useful ACTION_GET_CONTENT implementation. Returns a file:// Uri.
 */
public final class FileBrowserActivity extends Activity {

    private static final int BG = 0xFF0E1116;
    private static final int PANEL = 0xFF151A21;
    private static final int TEXT = 0xFFE6EAF0;
    private static final int MUTED = 0xFF8B949E;

    private static final String[] ROOTS = {
            "/sdcard",
            "/storage/emulated/0",
            "/accounts/1000/shared",
            "/accounts/1000/removable/sdcard",
            "/accounts/1000/shared/documents",
            "/accounts/1000/shared/downloads",
            "/accounts/1000/shared/camera",
            "/accounts/1000/shared/photos",
            "/accounts/1000/shared/pictures",
            "/accounts/1000/shared/Pictures",
            "/accounts/1000/shared/DCIM",
    };

    private File currentDir;
    private TextView pathView;
    private ListView listView;
    private BrowserAdapter adapter;
    private final List<File> items = new ArrayList<File>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();

        File start = null;
        String extra = getIntent().getStringExtra("path");
        if (extra != null && extra.length() > 0) start = new File(extra);
        if (start == null || !start.isDirectory()) start = firstRoot();
        currentDir = start;
        refresh();
    }

    private File firstRoot() {
        for (int i = 0; i < ROOTS.length; i++) {
            File f = new File(ROOTS[i]);
            if (f.isDirectory() && f.canRead()) return f;
        }
        return new File("/");
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(PANEL);
        top.setPadding(dp(6), dp(5), dp(8), dp(5));

        TextView up = new TextView(this);
        up.setText("↑");
        up.setTextSize(22);
        up.setTextColor(TEXT);
        up.setPadding(dp(12), 0, dp(12), 0);
        up.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                goUp();
            }
        });
        top.addView(up);

        pathView = new TextView(this);
        pathView.setTextSize(11);
        pathView.setTextColor(MUTED);
        pathView.setSingleLine(true);
        pathView.setEllipsize(android.text.TextUtils.TruncateAt.START);
        top.addView(pathView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView home = new TextView(this);
        home.setText(L.t("根目录", "Root"));
        home.setTextSize(11);
        home.setTextColor(TEXT);
        home.setPadding(dp(10), 0, dp(4), 0);
        home.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                currentDir = firstRoot();
                refresh();
            }
        });
        top.addView(home);

        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(22);
        close.setTextColor(TEXT);
        close.setPadding(dp(12), 0, dp(12), 0);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(close);

        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        listView = new ListView(this);
        listView.setBackgroundColor(BG);
        listView.setCacheColorHint(0);
        listView.setDivider(null);
        adapter = new BrowserAdapter();
        listView.setAdapter(adapter);

        TextView empty = new TextView(this);
        empty.setText(L.t("这个目录里没有子目录或图片\n可以点左上角 ↑ 返回上级", "No folders or images here.\nUse ↑ to go up."));
        empty.setTextSize(13);
        empty.setTextColor(MUTED);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(24), dp(24), dp(24), dp(24));

        FrameLayout frame = new FrameLayout(this);
        frame.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        listView.setEmptyView(empty);

        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position < 0 || position >= items.size()) return;
                File file = items.get(position);
                if (file.isDirectory()) {
                    currentDir = file;
                    refresh();
                } else {
                    Intent data = new Intent();
                    data.setData(Uri.fromFile(file));
                    setResult(RESULT_OK, data);
                    finish();
                }
            }
        });

        setContentView(root);
    }

    private void goUp() {
        File parent = currentDir == null ? null : currentDir.getParentFile();
        if (parent != null && parent.isDirectory() && parent.canRead()) {
            currentDir = parent;
            refresh();
        }
    }

    private void refresh() {
        items.clear();
        if (currentDir != null) {
            File[] files = currentDir.listFiles();
            if (files != null) {
                for (int i = 0; i < files.length; i++) {
                    File f = files[i];
                    if (f.getName().startsWith(".")) continue;
                    if (f.isDirectory()) {
                        items.add(f);
                    } else if (isImage(f.getName())) {
                        items.add(f);
                    }
                }
            }
        }
        Collections.sort(items, new Comparator<File>() {
            public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        if (pathView != null) {
            pathView.setText(currentDir == null ? "" : currentDir.getAbsolutePath());
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private static boolean isImage(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")
                || lower.endsWith(".gif") || lower.endsWith(".webp") || lower.endsWith(".bmp");
    }

    private final class BrowserAdapter extends BaseAdapter {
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
            File file = items.get(position);
            LinearLayout row = new LinearLayout(FileBrowserActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(11), dp(16), dp(11));

            TextView name = new TextView(FileBrowserActivity.this);
            name.setText((file.isDirectory() ? L.t("目录  ", "Folder  ") : L.t("图片  ", "Image  ")) + file.getName());
            name.setTextSize(15);
            name.setTextColor(TEXT);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            name.setTypeface(file.isDirectory() ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            row.addView(name, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (!file.isDirectory()) {
                TextView size = new TextView(FileBrowserActivity.this);
                size.setText(formatSize(file.length()));
                size.setTextSize(10);
                size.setTextColor(MUTED);
                row.addView(size);
            }
            return row;
        }
    }

    private static String formatSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024L * 1024L) return String.format(Locale.US, "%.0f KB", size / 1024.0);
        return String.format(Locale.US, "%.1f MB", size / (1024.0 * 1024.0));
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
