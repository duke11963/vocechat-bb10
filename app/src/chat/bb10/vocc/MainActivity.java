package chat.bb10.vocc;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity {

    private static final int BG = 0xFF0E1116;
    private static final int PANEL = 0xFF151A21;
    private static final int PANEL2 = 0xFF1B222B;
    private static final int TEXT = 0xFFE6EAF0;
    private static final int MUTED = 0xFF8B949E;
    private static final int ACCENT = 0xFF4FB3D9;

    private Session session;

    private ScrollView loginScroll;
    private EditText serverField;
    private EditText emailField;
    private EditText passwordField;
    private CheckBox insecureBox;
    private TextView loginStatus;
    private Button loginButton;

    private View listRoot;
    private TextView headerSubtitle;
    private TextView headerStatus;
    private ListView convList;
    private ConvAdapter adapter;
    private final List<Row> rows = new ArrayList<Row>();

    private boolean connected;
    private String connectionDetail;

    private final Session.Listener listener = new Session.Listener() {
        public void onMessage(Session.Message message) {
            if (adapter != null) adapter.notifyDataSetChanged();
        }

        public void onDirectoryChanged() {
            rebuildRows();
        }

        public void onConnectionChanged(boolean isConnected, String detail) {
            connected = isConnected;
            connectionDetail = detail;
            updateHeader();
        }

        public void onSessionEnded(String reason) {
            Toast.makeText(MainActivity.this, reason, Toast.LENGTH_LONG).show();
            session.logout();
            showLogin();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = Session.get(this);
        buildLoginView();
        buildListView();
        if (session.isLoggedIn()) {
            showList();
            session.startSse();
            refreshDirectory(false);
        } else {
            showLogin();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        session.addListener(listener);
        if (session.isLoggedIn()) {
            connected = session.isConnected();
            connectionDetail = null;
            rebuildRows();
            updateHeader();
        }
    }

    @Override
    protected void onPause() {
        session.removeListener(listener);
        super.onPause();
    }

    // ------------------------------------------------------------------ login

    private void buildLoginView() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(26), dp(28), dp(26), dp(28));

        TextView title = label("VoceChat", 30, TEXT, true);
        root.addView(title, matchWrap(0));
        TextView subtitle = label("BlackBerry 10 · 本地客户端 v1.4", 12, MUTED, false);
        root.addView(subtitle, matchWrap(dp(18)));

        serverField = edit("服务器地址（IP 默认 HTTP）");
        root.addView(serverField, matchWrap(dp(10)));

        emailField = edit("邮箱");
        emailField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        root.addView(emailField, matchWrap(dp(10)));

        passwordField = edit("密码");
        passwordField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordField.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    doLogin();
                    return true;
                }
                return false;
            }
        });
        root.addView(passwordField, matchWrap(dp(12)));

        insecureBox = new CheckBox(this);
        insecureBox.setText("允许自签名证书（仅限可信局域网）");
        insecureBox.setTextColor(MUTED);
        insecureBox.setTextSize(12);
        root.addView(insecureBox, matchWrap(dp(4)));

        loginButton = new Button(this);
        loginButton.setText("登 录");
        loginButton.setTextSize(16);
        loginButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                doLogin();
            }
        });
        root.addView(loginButton, matchWrap(dp(18)));

        loginStatus = label("", 12, 0xFFFF6B6B, false);
        root.addView(loginStatus, matchWrap(dp(10)));

        TextView hint = label("文本聊天客户端。登录后保持 Term49 之外的独立进程运行；\n"
                + "关闭应用即离线，没有系统级推送。", 11, MUTED, false);
        hint.setPadding(0, dp(22), 0, 0);
        root.addView(hint, matchWrap(0));

        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        loginScroll = scroll;
    }

    private void showLogin() {
        serverField.setText(session.getServer() == null ? "" : session.getServer());
        insecureBox.setChecked(session.isInsecure());
        loginStatus.setText("");
        loginButton.setEnabled(true);
        passwordField.setText("");
        setContentView(loginScroll);
    }

    private void doLogin() {
        final String server = serverField.getText().toString().trim();
        final String email = emailField.getText().toString().trim();
        final String password = passwordField.getText().toString();
        final boolean allowInsecure = insecureBox.isChecked();
        if (server.length() == 0 || email.length() == 0 || password.length() == 0) {
            loginStatus.setText("请填写服务器、邮箱和密码");
            return;
        }
        loginButton.setEnabled(false);
        loginStatus.setText("登录中…");
        new AsyncTask<Void, Void, String>() {
            protected String doInBackground(Void... params) {
                try {
                    session.login(server, email, password, allowInsecure);
                    return null;
                } catch (Exception e) {
                    return e.getMessage() == null ? e.toString() : e.getMessage();
                }
            }

            protected void onPostExecute(String error) {
                loginButton.setEnabled(true);
                if (error == null) {
                    passwordField.setText("");
                    showList();
                    session.startSse();
                    refreshDirectory(true);
                } else {
                    loginStatus.setText(error);
                }
            }
        }.execute();
    }

    // ------------------------------------------------------------------- list

    private void buildListView() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(PANEL);
        header.setPadding(dp(16), dp(12), dp(16), dp(10));
        TextView title = label("VoceChat", 20, TEXT, true);
        header.addView(title);
        headerSubtitle = label("", 12, MUTED, false);
        header.addView(headerSubtitle);
        headerStatus = label("连接中…", 11, MUTED, false);
        header.addView(headerStatus);
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        convList = new ListView(this);
        convList.setBackgroundColor(BG);
        convList.setCacheColorHint(0);
        convList.setDivider(null);
        adapter = new ConvAdapter();
        convList.setAdapter(adapter);
        convList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position < 0 || position >= rows.size()) return;
                Row row = rows.get(position);
                if (row.header) return;
                String key = ("g".equals(row.type) ? "g:" : "u:") + row.id;
                session.clearUnread(key);
                adapter.notifyDataSetChanged();
                Intent intent = new Intent(MainActivity.this, ChatActivity.class);
                intent.putExtra("type", row.type);
                intent.putExtra("id", row.id);
                intent.putExtra("name", row.name);
                startActivity(intent);
            }
        });
        root.addView(convList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setBackgroundColor(PANEL);
        footer.setPadding(dp(10), dp(8), dp(10), dp(8));

        Button refresh = new Button(this);
        refresh.setText("刷新");
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refreshDirectory(true);
            }
        });
        footer.addView(refresh, weightWrap());

        Button logout = new Button(this);
        logout.setText("退出");
        logout.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmLogout();
            }
        });
        footer.addView(logout, weightWrap());
        root.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        listRoot = root;
    }

    private void showList() {
        setContentView(listRoot);
        updateHeader();
        rebuildRows();
    }

    private void updateHeader() {
        if (headerSubtitle == null) return;
        String who = session.getUserName();
        String srv = session.getServer();
        headerSubtitle.setText((who == null ? "" : who) + "  ·  " + (srv == null ? "" : srv));
        if (connected) {
            headerStatus.setText("在线");
        } else {
            headerStatus.setText(connectionDetail == null || connectionDetail.length() == 0
                    ? "连接中…" : "离线 · " + connectionDetail);
        }
    }

    private void rebuildRows() {
        rows.clear();
        if (!session.isLoggedIn()) {
            if (adapter != null) adapter.notifyDataSetChanged();
            return;
        }
        List<Session.Group> groups = session.getGroups();
        rows.add(Row.header("群组"));
        if (groups.isEmpty()) {
            rows.add(Row.header("（没有群组）"));
        } else {
            for (int i = 0; i < groups.size(); i++) {
                Session.Group g = groups.get(i);
                rows.add(Row.item("g", g.gid, g.name));
            }
        }
        List<Session.Contact> contacts = session.getContacts();
        rows.add(Row.header("联系人"));
        if (contacts.isEmpty()) {
            rows.add(Row.header("（没有联系人）"));
        } else {
            for (int i = 0; i < contacts.size(); i++) {
                Session.Contact c = contacts.get(i);
                rows.add(Row.item("u", c.uid, c.name));
            }
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void refreshDirectory(final boolean showError) {
        new AsyncTask<Void, Void, String>() {
            protected String doInBackground(Void... params) {
                try {
                    session.loadDirectory();
                    return null;
                } catch (Exception e) {
                    return e.getMessage() == null ? e.toString() : e.getMessage();
                }
            }

            protected void onPostExecute(String error) {
                if (error != null && showError) {
                    Toast.makeText(MainActivity.this, error, Toast.LENGTH_LONG).show();
                }
                updateHeader();
                rebuildRows();
            }
        }.execute();
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("退出登录")
                .setMessage("将清除本机保存的 token。")
                .setPositiveButton("退出", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        session.logout();
                        connected = false;
                        connectionDetail = null;
                        showLogin();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ------------------------------------------------------------------ views

    private static final class Row {
        final boolean header;
        final String type;
        final int id;
        final String name;

        private Row(boolean header, String type, int id, String name) {
            this.header = header;
            this.type = type;
            this.id = id;
            this.name = name;
        }

        static Row header(String name) {
            return new Row(true, null, 0, name);
        }

        static Row item(String type, int id, String name) {
            return new Row(false, type, id, name);
        }
    }

    private final class ConvAdapter extends BaseAdapter {
        public int getCount() {
            return rows.size();
        }

        public Object getItem(int position) {
            return rows.get(position);
        }

        public long getItemId(int position) {
            return position;
        }

        public boolean areAllItemsEnabled() {
            return false;
        }

        public boolean isEnabled(int position) {
            return position >= 0 && position < rows.size() && !rows.get(position).header;
        }

        public View getView(int position, View convertView, ViewGroup parent) {
            Row row = rows.get(position);
            if (row.header) {
                TextView header = new TextView(MainActivity.this);
                header.setText(row.name);
                header.setTextSize(12);
                header.setTextColor(MUTED);
                header.setTypeface(Typeface.DEFAULT_BOLD);
                header.setPadding(dp(16), dp(14), dp(16), dp(6));
                return header;
            }
            LinearLayout item = new LinearLayout(MainActivity.this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(16), dp(11), dp(16), dp(11));

            TextView name = new TextView(MainActivity.this);
            name.setText(row.name);
            name.setTextSize(16);
            name.setTextColor(TEXT);
            name.setSingleLine(true);
            item.addView(name, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            String key = ("g".equals(row.type) ? "g:" : "u:") + row.id;
            int unread = session.getUnread(key);
            TextView badge = new TextView(MainActivity.this);
            badge.setText(unread > 0 ? String.valueOf(unread) : "");
            badge.setTextColor(ACCENT);
            badge.setTextSize(12);
            badge.setPadding(dp(8), 0, 0, 0);
            item.addView(badge);
            return item;
        }
    }

    private TextView label(String text, float sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private EditText edit(String hint) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setHintTextColor(MUTED);
        view.setTextColor(TEXT);
        view.setTextSize(15);
        view.setSingleLine(true);
        view.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable background = new GradientDrawable();
        background.setColor(PANEL2);
        background.setCornerRadius(dp(8));
        view.setBackgroundDrawable(background);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap(int bottomMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = bottomMargin;
        return lp;
    }

    private LinearLayout.LayoutParams weightWrap() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
