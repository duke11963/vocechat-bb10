package chat.bb10.vocc;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * Server-sent-events loop against /api/user/events.
 * Reconnects with exponential backoff and refreshes the token on 401.
 */
final class SseClient implements Runnable {

    private final Session session;
    private volatile boolean running = true;
    private volatile HttpURLConnection connection;
    private Thread thread;

    SseClient(Session session) {
        this.session = session;
    }

    void start() {
        thread = new Thread(this, "vocc-sse");
        thread.setDaemon(true);
        thread.start();
    }

    public void run() {
        long backoff = 2000;
        while (running) {
            try {
                session.ensureToken();
                final String server = session.getServer();
                final String token = session.getToken();
                if (server == null || token == null) throw new IOException(L.t("未登录", "Not logged in"));

                String url = server + "/api/user/events?limit=20&api-key="
                        + URLEncoder.encode(token, "UTF-8");
                long afterMid = session.getLastMid();
                if (afterMid > 0) url += "&after_mid=" + afterMid;

                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                connection = conn;
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(90000);
                conn.setUseCaches(false);
                conn.setRequestProperty("Accept", "text/event-stream");
                conn.setRequestProperty("Accept-Encoding", "identity");
                conn.setRequestProperty("Cache-Control", "no-cache");
                conn.setRequestProperty("User-Agent", "vocc-bb10/1.0 (BlackBerry 10)");

                int code = Net.responseCode(conn);
                if (code != 200) {
                    String body = "";
                    try {
                        body = Net.readAll(conn.getErrorStream());
                    } catch (Exception ignored) {
                    }
                    if (code == 401) {
                        try {
                            session.renewToken();
                        } catch (final Exception renewError) {
                            session.post(new Runnable() {
                                public void run() {
                                    session.dispatchSessionEnded(L.t("登录已过期，请重新登录", "Session expired; please log in again"));
                                }
                            });
                            break;
                        }
                    }
                    throw new IOException("HTTP " + code
                            + (body.trim().length() > 0 ? ": " + body.trim() : ""));
                }

                backoff = 2000;
                session.post(new Runnable() {
                    public void run() {
                        session.dispatchConnection(true, null);
                    }
                });

                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), "UTF-8"));
                StringBuilder data = null;
                String line;
                while (running && (line = reader.readLine()) != null) {
                    if (line.length() == 0) {
                        if (data != null) {
                            final String json = data.toString();
                            data = null;
                            session.post(new Runnable() {
                                public void run() {
                                    session.onSseEvent(json);
                                }
                            });
                        }
                    } else if (line.startsWith("data:")) {
                        String value = line.substring(5);
                        if (value.startsWith(" ")) value = value.substring(1);
                        if (data == null) data = new StringBuilder();
                        else data.append('\n');
                        data.append(value);
                    }
                }
            } catch (final Exception e) {
                if (!running) break;
                session.post(new Runnable() {
                    public void run() {
                        session.dispatchConnection(false, e.getMessage());
                    }
                });
            } finally {
                HttpURLConnection conn = connection;
                connection = null;
                if (conn != null) {
                    try {
                        conn.disconnect();
                    } catch (Exception ignored) {
                    }
                }
            }

            if (!running) break;
            try {
                Thread.sleep(backoff);
            } catch (InterruptedException e) {
                break;
            }
            backoff = Math.min(30000, backoff * 2);
        }
    }

    void stop() {
        running = false;
        HttpURLConnection conn = connection;
        if (conn != null) {
            try {
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }
        if (thread != null) thread.interrupt();
    }
}
