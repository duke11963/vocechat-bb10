package chat.bb10.vocc;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Process-wide VoceChat session: credentials, directory cache, SSE events.
 * All listener callbacks are delivered on the main thread.
 */
public final class Session {

    public interface Listener {
        void onMessage(Message message);

        void onDirectoryChanged();

        void onConnectionChanged(boolean connected, String detail);

        void onSessionEnded(String reason);
    }

    public static final class Contact {
        public final int uid;
        public final String name;
        public final String status;

        Contact(int uid, String name, String status) {
            this.uid = uid;
            this.name = name;
            this.status = status;
        }
    }

    public static final class Group {
        public final int gid;
        public final String name;

        Group(int gid, String name) {
            this.gid = gid;
            this.name = name;
        }
    }

    public static final class Message {
        public long mid;
        public int fromUid;
        public long createdAt;
        public String detailType;
        public String contentType;
        public String content;
        public int targetUid;
        public int targetGid;
        public String fileName;
        public String fileMime;
        public long fileSize;
        public int fileWidth;
        public int fileHeight;

        public String conversationKey(int me) {
            if (targetGid > 0) return "g:" + targetGid;
            int peer = (fromUid == me) ? targetUid : fromUid;
            return "u:" + peer;
        }
    }

    private static Session instance;

    private final Context appContext;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners =
            new CopyOnWriteArrayList<Listener>();
    private final Set<Long> seen = Collections.newSetFromMap(
            new ConcurrentHashMap<Long, Boolean>());
    private final Map<String, Integer> unread = new ConcurrentHashMap<String, Integer>();

    private volatile String server;
    private volatile String token;
    private volatile String refreshToken;
    private volatile String name;
    private volatile int uid;
    private volatile boolean insecure;
    private volatile long expiresAt;
    private volatile long lastMid;
    private volatile boolean ready;
    private volatile boolean connected;
    private volatile String activeKey;
    private volatile List<Contact> contacts = new ArrayList<Contact>();
    private volatile List<Group> groups = new ArrayList<Group>();
    private volatile Map<Integer, String> names = new ConcurrentHashMap<Integer, String>();
    private SseClient sse;

    private Session(Context context) {
        appContext = context.getApplicationContext();
        prefs = appContext.getSharedPreferences("vocc", Context.MODE_PRIVATE);
        loadPrefs();
        Net.configureTls(appContext, insecure);
    }

    public static synchronized Session get(Context context) {
        if (instance == null) instance = new Session(context);
        return instance;
    }

    private void loadPrefs() {
        server = prefs.getString("server", null);
        token = prefs.getString("token", null);
        refreshToken = prefs.getString("refresh", null);
        name = prefs.getString("name", null);
        uid = prefs.getInt("uid", 0);
        insecure = prefs.getBoolean("insecure", false);
        expiresAt = prefs.getLong("expires", 0);
        deviceId();
    }

    private void savePrefs() {
        SharedPreferences.Editor e = prefs.edit();
        e.putString("server", server);
        e.putString("token", token);
        e.putString("refresh", refreshToken);
        e.putString("name", name);
        e.putInt("uid", uid);
        e.putBoolean("insecure", insecure);
        e.putLong("expires", expiresAt);
        e.apply();
    }

    private String deviceId() {
        String d = prefs.getString("device", null);
        if (d == null) {
            d = "bb10-" + UUID.randomUUID().toString();
            prefs.edit().putString("device", d).apply();
        }
        return d;
    }

    public boolean isLoggedIn() {
        return token != null && token.length() > 0;
    }

    public String getServer() {
        return server;
    }

    public String getToken() {
        return token;
    }

    public String getUserName() {
        return name == null ? "" : name;
    }

    public int getUid() {
        return uid;
    }

    public boolean isInsecure() {
        return insecure;
    }

    public long getLastMid() {
        return lastMid;
    }

    public boolean isConnected() {
        return connected;
    }

    public List<Contact> getContacts() {
        return contacts;
    }

    public List<Group> getGroups() {
        return groups;
    }

    public String nameOf(int id) {
        if (id == uid) return name == null || name.length() == 0 ? L.t("我", "Me") : name;
        String n = names.get(Integer.valueOf(id));
        return n == null ? "u" + id : n;
    }

    public String groupName(int gid) {
        List<Group> gs = groups;
        for (int i = 0; i < gs.size(); i++) {
            if (gs.get(i).gid == gid) return gs.get(i).name;
        }
        return "g" + gid;
    }

    public int getUnread(String key) {
        Integer n = unread.get(key);
        return n == null ? 0 : n.intValue();
    }

    public void clearUnread(String key) {
        if (key != null) unread.remove(key);
    }

    public void setActiveKey(String key) {
        activeKey = key;
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    void post(Runnable runnable) {
        mainHandler.post(runnable);
    }

    // ------------------------------------------------------------------ auth

    public void login(String serverInput, String email, String password,
                      boolean allowInsecure) throws IOException {
        String srv = normalizeServer(serverInput);
        Net.configureTls(appContext, allowInsecure);
        server = srv;
        try {
            JSONObject credential = new JSONObject();
            credential.put("type", "password");
            credential.put("email", email);
            credential.put("password", password);

            JSONObject body = new JSONObject();
            body.put("credential", credential);
            body.put("device", deviceId());
            body.put("device_token", "");

            String response = Net.request(this, "POST", "/token/login",
                    body.toString(), "application/json");
            JSONObject o = new JSONObject(response);
            JSONObject user = o.getJSONObject("user");
            token = o.getString("token");
            refreshToken = o.optString("refresh_token", "");
            uid = user.optInt("uid", 0);
            name = user.optString("name", "u" + uid);
            long ttl = o.optLong("expired_in", 0);
            expiresAt = ttl > 0 ? System.currentTimeMillis() + ttl * 1000L : 0;
            insecure = allowInsecure;
            ready = false;
            seen.clear();
            unread.clear();
            lastMid = 0;
            contacts = new ArrayList<Contact>();
            groups = new ArrayList<Group>();
            names = new ConcurrentHashMap<Integer, String>();
            savePrefs();
        } catch (Net.HttpError e) {
            throw new IOException(loginErrorMessage(e.status));
        } catch (JSONException e) {
            throw new IOException(L.t("服务器返回格式错误: ", "Unexpected server response: ") + e.getMessage());
        }
    }

    private static String loginErrorMessage(int status) {
        switch (status) {
            case 401:
                return L.t("邮箱或密码错误", "Wrong email or password");
            case 403:
                return L.t("服务器不允许密码登录", "Password login is disabled");
            case 404:
                return L.t("用户不存在", "User does not exist");
            case 409:
                return L.t("邮箱冲突", "Email conflict");
            case 410:
                return L.t("账号未关联", "Account not linked");
            case 423:
                return L.t("账号已被冻结", "Account frozen");
            default:
                return L.t("登录失败（HTTP ", "Login failed (HTTP ") + status + L.t("）", ")");
        }
    }

    synchronized void ensureToken() throws IOException {
        if (token == null || token.length() == 0) throw new IOException(L.t("未登录", "Not logged in"));
        if (expiresAt > 0 && System.currentTimeMillis() > expiresAt - 60000L) {
            renewToken();
        }
    }

    synchronized void renewToken() throws IOException {
        if (refreshToken == null || refreshToken.length() == 0) {
            throw new IOException(L.t("登录已过期，请重新登录", "Session expired; please log in again"));
        }
        try {
            JSONObject body = new JSONObject();
            body.put("token", token);
            body.put("refresh_token", refreshToken);
            String response = Net.request(this, "POST", "/token/renew",
                    body.toString(), "application/json");
            JSONObject o = new JSONObject(response);
            token = o.getString("token");
            refreshToken = o.optString("refresh_token", refreshToken);
            long ttl = o.optLong("expired_in", 0);
            expiresAt = ttl > 0 ? System.currentTimeMillis() + ttl * 1000L : 0;
            savePrefs();
        } catch (JSONException e) {
            throw new IOException(L.t("续期失败: ", "Token renew failed: ") + e.getMessage());
        }
    }

    String api(String method, String path, String body, String contentType) throws IOException {
        return apiWithHeaders(method, path, body, contentType, null);
    }

    String apiWithHeaders(String method, String path, String body, String contentType,
                          Map<String, String> headers) throws IOException {
        ensureToken();
        try {
            return Net.request(this, method, path, body, contentType, headers);
        } catch (Net.HttpError e) {
            if (e.status == 401 && refreshToken != null && refreshToken.length() > 0) {
                renewToken();
                return Net.request(this, method, path, body, contentType, headers);
            }
            throw e;
        }
    }

    // ------------------------------------------------------------ directory

    public void loadDirectory() throws IOException {
        IOException firstError = null;
        JSONArray users = null;
        JSONArray contactArray = null;
        JSONArray groupArray = null;
        try {
            users = new JSONArray(api("GET", "/user", null, null));
        } catch (Exception e) {
            firstError = asIOException(e);
        }
        try {
            contactArray = new JSONArray(api("GET", "/user/contacts", null, null));
        } catch (Exception e) {
            if (firstError == null) firstError = asIOException(e);
        }
        try {
            groupArray = new JSONArray(api("GET", "/group", null, null));
        } catch (Exception e) {
            if (firstError == null) firstError = asIOException(e);
        }
        if (users == null && contactArray == null) {
            throw firstError != null ? firstError : new IOException(L.t("无法加载会话列表", "Could not load conversations"));
        }

        Map<Integer, String> newNames = new ConcurrentHashMap<Integer, String>();
        if (uid > 0) newNames.put(Integer.valueOf(uid), name == null ? L.t("我", "Me") : name);

        if (users != null) {
            for (int i = 0; i < users.length(); i++) {
                JSONObject u = users.optJSONObject(i);
                if (u == null) continue;
                int id = u.optInt("uid", 0);
                if (id > 0) {
                    newNames.put(Integer.valueOf(id), u.optString("name", "u" + id));
                }
            }
        }

        List<Contact> newContacts = new ArrayList<Contact>();
        if (contactArray != null) {
            for (int i = 0; i < contactArray.length(); i++) {
                JSONObject c = contactArray.optJSONObject(i);
                if (c == null) continue;
                int id;
                String contactName;
                JSONObject info = c.optJSONObject("target_info");
                if (c.has("target_uid")) {
                    id = c.optInt("target_uid", 0);
                    contactName = info != null ? info.optString("name", "u" + id) : "u" + id;
                } else {
                    id = c.optInt("uid", 0);
                    contactName = c.optString("name", "u" + id);
                }
                if (id <= 0) continue;
                newNames.put(Integer.valueOf(id), contactName);
                JSONObject contactInfo = c.optJSONObject("contact_info");
                String status = contactInfo != null ? contactInfo.optString("status", "") : "";
                newContacts.add(new Contact(id, contactName, status));
            }
        }
        Collections.sort(newContacts, new Comparator<Contact>() {
            public int compare(Contact a, Contact b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });

        List<Group> newGroups = new ArrayList<Group>();
        if (groupArray != null) {
            for (int i = 0; i < groupArray.length(); i++) {
                JSONObject g = groupArray.optJSONObject(i);
                if (g == null) continue;
                int gid = g.optInt("gid", 0);
                if (gid > 0) newGroups.add(new Group(gid, g.optString("name", "g" + gid)));
            }
        }
        Collections.sort(newGroups, new Comparator<Group>() {
            public int compare(Group a, Group b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });

        names = newNames;
        contacts = newContacts;
        groups = newGroups;
    }

    private static IOException asIOException(Exception e) {
        if (e instanceof IOException) return (IOException) e;
        return new IOException(e.getMessage() == null ? e.toString() : e.getMessage());
    }

    public List<Message> fetchHistory(String type, int id, int limit) throws IOException {
        String path = "g".equals(type)
                ? "/group/" + id + "/history?limit=" + limit
                : "/user/" + id + "/history?limit=" + limit;
        String response = api("GET", path, null, null);
        List<Message> result = new ArrayList<Message>();
        try {
            JSONArray array = new JSONArray(response);
            for (int i = 0; i < array.length(); i++) {
                Message m = parseMessage(array.optJSONObject(i));
                if (m != null) result.add(m);
            }
        } catch (JSONException e) {
            throw new IOException(L.t("历史消息格式错误", "Unexpected history response"));
        }
        Collections.sort(result, new Comparator<Message>() {
            public int compare(Message a, Message b) {
                if (a.mid < b.mid) return -1;
                if (a.mid > b.mid) return 1;
                return 0;
            }
        });
        return result;
    }

    public long sendText(String type, int id, String text) throws IOException {
        String path = "g".equals(type)
                ? "/group/" + id + "/send"
                : "/user/" + id + "/send";
        String response = api("POST", path, text, "text/plain");
        long mid;
        try {
            mid = Long.parseLong(response.trim());
        } catch (NumberFormatException e) {
            mid = 0;
        }
        if (mid > 0) {
            seen.add(Long.valueOf(mid));
            if (mid > lastMid) lastMid = mid;
        }
        return mid;
    }

    public static final class UploadResult {
        public String path;
        public long size;
    }

    /**
     * Upload an image and send it as a vocechat/file message:
     *   prepare -> multipart upload -> send with X-Properties.
     */
    public long sendImage(String type, int id, String fileName, String mime,
                          byte[] data, int width, int height) throws IOException {
        String fileId = prepareUpload(fileName, mime);
        UploadResult uploaded = uploadFile(fileId, fileName, mime, data);
        if (uploaded.path == null || uploaded.path.length() == 0) {
            throw new IOException(L.t("上传失败", "Upload failed"));
        }
        return sendFileMessage(type, id, uploaded.path, fileName, mime,
                data.length, width, height, "vocechat/file");
    }

    public long sendAudio(String type, int id, String fileName, String mime,
                          byte[] data) throws IOException {
        String fileId = prepareUpload(fileName, mime);
        UploadResult uploaded = uploadFile(fileId, fileName, mime, data);
        if (uploaded.path == null || uploaded.path.length() == 0) {
            throw new IOException(L.t("上传失败", "Upload failed"));
        }
        return sendFileMessage(type, id, uploaded.path, fileName, mime,
                data.length, 0, 0, "vocechat/audio");
    }

    private String prepareUpload(String fileName, String mime) throws IOException {
        try {
            JSONObject body = new JSONObject();
            body.put("content_type", mime);
            body.put("filename", fileName);
            String response = api("POST", "/resource/file/prepare",
                    body.toString(), "application/json");
            Object value = new JSONTokener(response).nextValue();
            String fileId = String.valueOf(value);
            if (fileId.length() == 0) throw new IOException(L.t("上传准备失败", "Upload preparation failed"));
            return fileId;
        } catch (JSONException e) {
            throw new IOException(L.t("上传准备失败", "Upload preparation failed"));
        }
    }

    private UploadResult uploadFile(String fileId, String fileName, String mime,
                                    byte[] data) throws IOException {
        String boundary = "----vocc" + System.currentTimeMillis();
        ByteArrayOutputStream body = new ByteArrayOutputStream(data.length + 1024);
        writeUtf8(body, "--" + boundary + "\r\n");
        writeUtf8(body, "Content-Disposition: form-data; name=\"file_id\"\r\n\r\n");
        writeUtf8(body, fileId + "\r\n");
        writeUtf8(body, "--" + boundary + "\r\n");
        writeUtf8(body, "Content-Disposition: form-data; name=\"chunk_is_last\"\r\n\r\n");
        writeUtf8(body, "true\r\n");
        writeUtf8(body, "--" + boundary + "\r\n");
        writeUtf8(body, "Content-Disposition: form-data; name=\"chunk_data\"; filename=\""
                + partFileName(mime) + "\"\r\n");
        writeUtf8(body, "Content-Type: " + mime + "\r\n\r\n");
        body.write(data);
        writeUtf8(body, "\r\n--" + boundary + "--\r\n");

        for (int attempt = 0; attempt < 2; attempt++) {
            ensureToken();
            HttpURLConnection conn = null;
            try {
                URL url = new URL(getServer() + "/api/resource/file/upload");
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(body.size());
                conn.setRequestProperty("Content-Type",
                        "multipart/form-data; boundary=" + boundary);
                conn.setRequestProperty("X-API-Key", token);
                conn.setRequestProperty("User-Agent", "vocc-bb10/1.2 (BlackBerry 10)");
                OutputStream out = conn.getOutputStream();
                try {
                    body.writeTo(out);
                    out.flush();
                } finally {
                    Net.closeQuietly(out);
                }
                int code = Net.responseCode(conn);
                InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                String text = Net.readAll(in);
                Net.closeQuietly(in);
                if (code == 401 && attempt == 0) {
                    renewToken();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new IOException(L.t("上传失败（HTTP ", "Upload failed (HTTP ") + code + L.t("）", ")"));
                }
                JSONObject result = new JSONObject(text);
                UploadResult uploaded = new UploadResult();
                uploaded.path = result.optString("path", "");
                uploaded.size = result.optLong("size", data.length);
                return uploaded;
            } catch (JSONException e) {
                throw new IOException(L.t("上传响应格式错误", "Unexpected upload response"));
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        throw new IOException(L.t("上传失败", "Upload failed"));
    }

    private long sendFileMessage(String type, int id, String path, String fileName,
                                 String mime, long size, int width, int height,
                                 String messageContentType)
            throws IOException {
        try {
            JSONObject properties = new JSONObject();
            properties.put("name", fileName);
            properties.put("content_type", mime);
            properties.put("size", size);
            if (width > 0) properties.put("width", width);
            if (height > 0) properties.put("height", height);
            String encoded = Base64.encodeToString(
                    properties.toString().getBytes("UTF-8"), Base64.NO_WRAP);

            Map<String, String> headers = new HashMap<String, String>();
            headers.put("X-Properties", encoded);

            JSONObject body = new JSONObject();
            body.put("path", path);
            String sendPath = "g".equals(type)
                    ? "/group/" + id + "/send"
                    : "/user/" + id + "/send";
            String response = apiWithHeaders("POST", sendPath, body.toString(),
                    messageContentType, headers);
            long mid = Long.parseLong(response.trim());
            if (mid > 0) {
                seen.add(Long.valueOf(mid));
                if (mid > lastMid) lastMid = mid;
            }
            return mid;
        } catch (JSONException e) {
            throw new IOException(L.t("发送失败", "Failed to send"));
        } catch (NumberFormatException e) {
            throw new IOException(L.t("发送图片失败", "Failed to send image"));
        }
    }

    private static void writeUtf8(ByteArrayOutputStream out, String value) throws IOException {
        out.write(value.getBytes("UTF-8"));
    }

    private static String partFileName(String mime) {
        if (mime == null) return "image.jpg";
        String lower = mime.toLowerCase();
        if (lower.contains("png")) return "image.png";
        if (lower.contains("gif")) return "image.gif";
        if (lower.contains("webp")) return "image.webp";
        if (lower.contains("bmp")) return "image.bmp";
        return "image.jpg";
    }

    public void markReadAsync(final String type, final int id, final long mid) {
        if (mid <= 0) return;
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    JSONObject item = new JSONObject();
                    item.put("g".equals(type) ? "gid" : "uid", id);
                    item.put("mid", mid);
                    JSONArray array = new JSONArray();
                    array.put(item);
                    JSONObject body = new JSONObject();
                    body.put("g".equals(type) ? "groups" : "users", array);
                    api("POST", "/user/read-index", body.toString(), "application/json");
                } catch (Exception ignored) {
                }
            }
        }, "vocc-read");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ SSE

    public synchronized void startSse() {
        if (sse == null && isLoggedIn()) {
            Net.configureTls(appContext, insecure);
            sse = new SseClient(this);
            sse.start();
        }
    }

    public synchronized void stopSse() {
        if (sse != null) {
            sse.stop();
            sse = null;
        }
    }

    public void onSseEvent(String json) {
        try {
            JSONObject event = new JSONObject(json);
            String type = event.optString("type", "");
            if ("chat".equals(type)) {
                handleChat(event);
            } else if ("ready".equals(type)) {
                ready = true;
                dispatchConnection(true, null);
            } else if ("users_log".equals(type)) {
                JSONArray logs = event.optJSONArray("logs");
                if (logs != null) {
                    for (int i = 0; i < logs.length(); i++) {
                        JSONObject log = logs.optJSONObject(i);
                        if (log == null) continue;
                        int id = log.optInt("uid", 0);
                        if (id <= 0) continue;
                        if ("delete".equals(log.optString("action", ""))) {
                            Map<Integer, String> copy = new ConcurrentHashMap<Integer, String>(names);
                            copy.remove(Integer.valueOf(id));
                            names = copy;
                        } else {
                            String n = log.optString("name", null);
                            if (n != null) {
                                Map<Integer, String> copy =
                                        new ConcurrentHashMap<Integer, String>(names);
                                copy.put(Integer.valueOf(id), n);
                                names = copy;
                            }
                        }
                    }
                    dispatchDirectory();
                }
            } else if ("users_snapshot".equals(type)) {
                JSONArray users = event.optJSONArray("users");
                if (users != null) {
                    Map<Integer, String> copy = new ConcurrentHashMap<Integer, String>(names);
                    for (int i = 0; i < users.length(); i++) {
                        JSONObject u = users.optJSONObject(i);
                        if (u == null) continue;
                        int id = u.optInt("uid", 0);
                        if (id > 0) copy.put(Integer.valueOf(id), u.optString("name", "u" + id));
                    }
                    names = copy;
                    dispatchDirectory();
                }
            } else if ("related_groups".equals(type)) {
                mergeGroups(event.optJSONArray("groups"));
                dispatchDirectory();
            } else if ("joined_group".equals(type)) {
                JSONObject g = event.optJSONObject("group");
                if (g != null) {
                    addOrUpdateGroup(g.optInt("gid", 0), g.optString("name", ""));
                    dispatchDirectory();
                }
            } else if ("group_changed".equals(type)) {
                addOrUpdateGroup(event.optInt("gid", 0), event.optString("name", ""));
                dispatchDirectory();
            } else if ("kick".equals(type)) {
                stopSse();
                dispatchSessionEnded(event.optString("reason", L.t("会话已结束", "Session ended")));
            }
        } catch (JSONException ignored) {
        }
    }

    private void handleChat(JSONObject event) {
        Message message = parseMessage(event);
        if (message == null) return;
        if (message.mid > 0) {
            if (seen.contains(Long.valueOf(message.mid))) return;
            seen.add(Long.valueOf(message.mid));
            if (message.mid > lastMid) lastMid = message.mid;
        }
        if (!ready) return; // initial replay; history is loaded per conversation

        String key = message.conversationKey(uid);
        if (key != null && !key.equals(activeKey)) {
            Integer old = unread.get(key);
            unread.put(key, Integer.valueOf(old == null ? 1 : old.intValue() + 1));
        }
        for (Listener l : listeners) {
            l.onMessage(message);
        }
    }

    private void mergeGroups(JSONArray array) {
        if (array == null) return;
        for (int i = 0; i < array.length(); i++) {
            JSONObject g = array.optJSONObject(i);
            if (g == null) continue;
            int gid = g.optInt("gid", 0);
            if (gid <= 0) continue;
            addOrUpdateGroup(gid, g.optString("name", ""));
        }
    }

    private void addOrUpdateGroup(int gid, String groupName) {
        if (gid <= 0) return;
        List<Group> copy = new ArrayList<Group>(groups);
        boolean found = false;
        for (int i = 0; i < copy.size(); i++) {
            if (copy.get(i).gid == gid) {
                if (groupName != null && groupName.length() > 0) {
                    copy.set(i, new Group(gid, groupName));
                }
                found = true;
                break;
            }
        }
        if (!found && groupName != null && groupName.length() > 0) {
            copy.add(new Group(gid, groupName));
        }
        Collections.sort(copy, new Comparator<Group>() {
            public int compare(Group a, Group b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        groups = copy;
    }

    private static Message parseMessage(JSONObject event) {
        if (event == null) return null;
        // SSE events have type="chat"; /history returns bare ChatMessage
        // objects with no type field, so an empty type is valid here.
        String eventType = event.optString("type", "");
        if (eventType.length() > 0 && !"chat".equals(eventType)) return null;
        JSONObject detail = event.optJSONObject("detail");
        if (detail == null) return null;
        String detailType = detail.optString("type", "");
        if (!"normal".equals(detailType) && !"reply".equals(detailType)) return null;

        Message m = new Message();
        m.mid = event.optLong("mid", 0);
        m.fromUid = event.optInt("from_uid", 0);
        m.createdAt = event.optLong("created_at", 0);
        m.detailType = detailType;
        m.contentType = detail.optString("content_type", "text/plain");
        m.content = detail.optString("content", "");
        JSONObject properties = detail.optJSONObject("properties");
        if (properties != null) {
            m.fileName = properties.optString("name", "");
            m.fileMime = properties.optString("content_type", "");
            m.fileSize = properties.optLong("size", 0);
            m.fileWidth = properties.optInt("width", 0);
            m.fileHeight = properties.optInt("height", 0);
        }
        JSONObject target = event.optJSONObject("target");
        if (target != null) {
            if (target.has("gid")) m.targetGid = target.optInt("gid", 0);
            if (target.has("uid")) m.targetUid = target.optInt("uid", 0);
        }
        return m;
    }

    // -------------------------------------------------------------- dispatch

    void dispatchConnection(boolean isConnected, String detail) {
        connected = isConnected;
        for (Listener l : listeners) {
            l.onConnectionChanged(isConnected, detail);
        }
    }

    void dispatchSessionEnded(String reason) {
        for (Listener l : listeners) {
            l.onSessionEnded(reason);
        }
    }

    private void dispatchDirectory() {
        for (Listener l : listeners) {
            l.onDirectoryChanged();
        }
    }

    public void logout() {
        stopSse();
        token = null;
        refreshToken = null;
        name = "";
        uid = 0;
        expiresAt = 0;
        ready = false;
        connected = false;
        lastMid = 0;
        seen.clear();
        unread.clear();
        contacts = new ArrayList<Contact>();
        groups = new ArrayList<Group>();
        names = new ConcurrentHashMap<Integer, String>();
        savePrefs();
        dispatchDirectory();
    }

    // --------------------------------------------------------------- helpers

    private static String normalizeServer(String input) throws IOException {
        String s = input == null ? "" : input.trim();
        if (s.length() == 0) throw new IOException(L.t("请填写服务器地址", "Enter the server URL"));
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            String host = s;
            int slash = host.indexOf('/');
            if (slash >= 0) host = host.substring(0, slash);
            s = (isPrivateHost(host) || isIpLiteral(host) ? "http://" : "https://") + s;
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /**
     * Self-hosted VoceChat is very often plain HTTP on an IP:port. Treat a
     * bare IPv4 literal as HTTP; a domain name still defaults to HTTPS.
     */
    private static boolean isIpLiteral(String host) {
        String h = host;
        int colon = h.indexOf(':');
        if (colon >= 0) h = h.substring(0, colon);
        if (h.length() == 0) return false;
        boolean dot = false;
        for (int i = 0; i < h.length(); i++) {
            char c = h.charAt(i);
            if (c == '.') {
                dot = true;
            } else if (c < '0' || c > '9') {
                return false;
            }
        }
        return dot;
    }

    private static boolean isPrivateHost(String host) {
        String h = host;
        int colon = h.indexOf(':');
        if (colon >= 0) h = h.substring(0, colon);
        h = h.toLowerCase();
        if (h.equals("localhost") || h.equals("127.0.0.1") || h.endsWith(".local")) {
            return true;
        }
        if (h.startsWith("10.") || h.startsWith("192.168.")) return true;
        if (h.startsWith("172.")) {
            String[] parts = h.split("\\.");
            if (parts.length > 1) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return false;
    }
}
