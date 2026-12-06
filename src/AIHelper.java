/**
 * AIHelper.java
 *
 * Thin, dependency-free client for an OpenAI-compatible chat
 * completion endpoint. It exists so the game can narrate quests,
 * NPC hints, training scenes, and campaign endings with real AI -
 * while the whole game still runs offline when the service is
 * unavailable.
 *
 * <p>Key rules of this class:</p>
 * <ul>
 *   <li>Reads API_KEY, API_URL, and MODEL from config.txt (no
 *       properties framework - a manual scanner loop).</li>
 *   <li>Builds the JSON request body by hand with StringBuilder
 *       (no Gson/Jackson - plain Java SE only).</li>
 *   <li>Parses the assistant reply out of the JSON response using
 *       only indexOf() and substring().</li>
 *   <li>Appends every prompt/reply pair with a timestamp to
 *       ai_log.txt (fails silently if logging is impossible).</li>
 *   <li>Throws the checked {@link AIServiceException} on any
 *       failure; callers MUST catch it and fall back offline.</li>
 * </ul>
 *
 * config.txt format (one key=value per line, # comments allowed):
 * <pre>
 * API_KEY=sk-...
 * API_URL=https://api.example.com/v1/chat/completions
 * MODEL=gpt-4o-mini
 * </pre>
 *
 * @author Guardians of the Wilds
 */

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class AIHelper {

    /** Name of the configuration file read by this helper. */
    public static final String CONFIG_FILE = "config.txt";

    /** Name of the append-only prompt/reply log file. */
    public static final String AI_LOG_FILE = "ai_log.txt";

    /** Connection/read timeout for the HTTP call, in milliseconds. */
    private static final int TIMEOUT_MS = 20000;

    /** Config values, loaded once by loadConfig(). */
    private String apiKey;
    private String apiUrl;
    private String model;

    /** Timestamp format used in ai_log.txt. */
    private static final DateTimeFormatter TS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * Constructs an AIHelper that immediately loads config.txt.
     *
     * @throws AIServiceException if config.txt is missing, unreadable,
     *                            or the API key is empty
     */
    public AIHelper() throws AIServiceException {
        loadConfig();
    }

    /**
     * Loads API_KEY, API_URL, and MODEL from config.txt using a
     * manual line loop (no java.util.Properties).
     *
     * @throws AIServiceException if the file is missing or the key empty
     */
    private void loadConfig() throws AIServiceException {
        File file = new File(CONFIG_FILE);
        if (!file.exists() || !file.isFile()) {
            throw new AIServiceException("config.txt not found - AI narration disabled (offline mode).");
        }
        this.apiKey = "";
        this.apiUrl = "";
        this.model = "";
        try (BufferedReader br = new BufferedReader(
                new java.io.FileReader(file, StandardCharsets.UTF_8))) {
            String line = br.readLine();
            while (line != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    int eq = trimmed.indexOf('=');
                    if (eq > 0) {
                        String key = trimmed.substring(0, eq).trim();
                        String value = trimmed.substring(eq + 1).trim();
                        assignIfKnown(key, value);
                    }
                }
                line = br.readLine();
            }
        } catch (IOException ioe) {
            throw new AIServiceException("Could not read config.txt - AI narration disabled (offline mode).", ioe);
        }
        if (apiKey == null || apiKey.isEmpty()) {
            throw new AIServiceException("API_KEY is missing or empty in config.txt - AI narration disabled (offline mode).");
        }
        if (apiUrl == null || apiUrl.isEmpty()) {
            apiUrl = "https://api.openai.com/v1/chat/completions";
        }
        if (model == null || model.isEmpty()) {
            model = "gpt-4o-mini";
        }
    }

    /**
     * Assigns one key=value pair to its field if recognised.
     *
     * @param key   the config key
     * @param value the config value
     */
    private void assignIfKnown(String key, String value) {
        if (key.equalsIgnoreCase("API_KEY")) {
            this.apiKey = value;
        } else if (key.equalsIgnoreCase("API_URL")) {
            this.apiUrl = value;
        } else if (key.equalsIgnoreCase("MODEL")) {
            this.model = value;
        }
    }

    /**
     * Returns true when a usable API key is loaded.
     *
     * @return true if configured
     */
    public boolean isConfigured() {
        return apiKey != null && !apiKey.isEmpty();
    }

    /**
     * Sends one user prompt to the chat completion endpoint and
     * returns the assistant reply text. Every prompt/reply pair is
     * appended (with timestamp) to ai_log.txt. Falls back to a
     * retry with a different content boundary if the model rejects
     * the request JSON.
     *
     * @param prompt the full user prompt
     * @return the assistant reply text
     * @throws AIServiceException on missing/invalid key, network
     *                            failure, or non-2xx HTTP status
     */
    public String askAI(String prompt) throws AIServiceException {
        if (!isConfigured()) {
            throw new AIServiceException("API key not configured - AI narration disabled (offline mode).");
        }
        String boundary = "GoWildsFormBoundary7381";
        String body = buildMultipartBody(prompt, boundary);
        String reply;
        try {
            reply = postJson(apiUrl, body, boundary, 0);
        } catch (AIServiceException first) {
            // Some endpoints dislike multipart; retry as plain JSON.
            try {
                String jsonBody = buildJsonBody(prompt);
                reply = postJson(apiUrl, jsonBody, null, 0);
            } catch (AIServiceException second) {
                logToFile(prompt, "FAILED: " + second.getMessage());
                throw second;
            }
        }
        logToFile(prompt, reply);
        return reply;
    }

    /**
     * Builds a plain application/json request body by hand.
     *
     * @param prompt the user prompt
     * @return a JSON string for the chat completions endpoint
     */
    private String buildJsonBody(String prompt) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"model\":\"");
        sb.append(escape(model));
        sb.append("\",\"messages\":[{\"role\":\"system\",\"content\":\"");
        sb.append(escape("You narrate an eco-quest RPG. STYLE RULES (strict): "
                + "keep every reply SHORT and punchy - 1 to 2 crisp sentences. "
                + "Use fun, energetic, plain everyday English. State clear "
                + "outcomes with concrete numbers when given (e.g. 'EcoHealth "
                + "jumped +8!'). STRICTLY FORBIDDEN: poetry, riddles, metaphors, "
                + "archaic or fancy words, long descriptions. STAT RULES "
                + "(strict): the ONLY valid stats in this game are Strength, "
                + "Wisdom, Agility, and Luck. NEVER mention Dex, Dexterity, "
                + "Intelligence, Charisma, Constitution, or Nature - those do "
                + "not exist in this game. Players should always instantly "
                + "understand what happened and what to do next."));
        sb.append("\"},{\"role\":\"user\",\"content\":\"");
        sb.append(escape(prompt));
        sb.append("\"}]}");
        return sb.toString();
    }

    /**
     * Builds a multipart/form-data request body (OpenAI-compatible
     * style) with an embedded JSON part. First strategy used by
     * askAI; some local gateways only accept this shape.
     *
     * @param prompt   the user prompt
     * @param boundary the multipart boundary token
     * @return the multipart body string
     */
    private String buildMultipartBody(String prompt, String boundary) {
        String json = buildJsonBody(prompt);
        String crlf = "\r\n";
        StringBuilder sb = new StringBuilder();
        sb.append("--").append(boundary).append(crlf);
        sb.append("Content-Disposition: form-data; name=\"request\"").append(crlf);
        sb.append("Content-Type: application/json").append(crlf).append(crlf);
        sb.append(json).append(crlf);
        sb.append("--").append(boundary).append("--").append(crlf);
        return sb.toString();
    }

    /**
     * Posts a body to the endpoint and returns the parsed assistant
     * reply.
     *
     * @param urlStr    endpoint URL
     * @param body      request body
     * @param boundary  multipart boundary, or null for plain JSON
     * @param usedAuth  auth scheme index (0 = Bearer, 1 = raw key)
     * @return the assistant reply text
     * @throws AIServiceException on network failure or bad status
     */
    private String postJson(String urlStr, String body, String boundary, int usedAuth)
            throws AIServiceException {
        HttpURLConnection conn = null;
        try {
            URL url = URI.create(urlStr).toURL();
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type",
                    boundary != null
                            ? "multipart/form-data; boundary=" + boundary
                            : "application/json; charset=utf-8");
            if (usedAuth == 0) {
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            } else {
                conn.setRequestProperty("Authorization", apiKey);
            }
            conn.setRequestProperty("Accept", "application/json");
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (java.io.OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }
            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                String errText = readStream(conn.getErrorStream());
                // 401/403 with Bearer: some gateways want the raw key.
                if ((status == 401 || status == 403) && usedAuth == 0) {
                    String retryBody = (boundary != null)
                            ? buildMultipartBody(getLastPrompt(body), boundary)
                            : buildJsonBody(getLastPrompt(body));
                    return postJson(urlStr, retryBody, boundary, 1);
                }
                throw new AIServiceException("AI service returned HTTP " + status
                        + (errText.isEmpty() ? "" : " - " + trimTo(errText, 200)));
            }
            String response = readStream(conn.getInputStream());
            String reply = extractAssistantReply(response);
            if (reply == null || reply.isEmpty()) {
                throw new AIServiceException("AI service reply could not be parsed.");
            }
            return reply;
        } catch (java.io.IOException ioe) {
            throw new AIServiceException("Network failure while contacting the AI service (offline mode).", ioe);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * Best-effort recovery of the user prompt from a request body,
     * used only when a retry must rebuild the body.
     *
     * @param body the previous request body (JSON or multipart)
     * @return the user prompt text found in it
     */
    private String getLastPrompt(String body) {
        int idx = body.lastIndexOf("\"role\":\"user\",\"content\":\"");
        if (idx < 0) {
            return "Narrate the outcome of an eco-quest.";
        }
        int start = idx + "\"role\":\"user\",\"content\":\"".length();
        int end = body.indexOf("\"}", start);
        if (end < 0) {
            end = body.length();
        }
        return unescape(body.substring(start, end));
    }

    /**
     * Reads an entire stream into one string (UTF-8). Tolerates a
     * null stream (returns an empty string).
     *
     * @param stream the stream to read
     * @return the full text of the stream
     * @throws IOException if reading fails
     */
    private String readStream(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line = br.readLine();
            while (line != null) {
                sb.append(line);
                line = br.readLine();
            }
        }
        return sb.toString();
    }

    /**
     * Extracts the assistant reply text from a chat completion JSON
     * response using only indexOf()/substring(). Searches for the
     * "content" key after the "message" key, handles JSON string
     * escapes, and stops at the enclosing quote.
     *
     * @param json the raw response body
     * @return the reply text, or null if it cannot be found
     */
    public static String extractAssistantReply(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        // Prefer the content nested inside "message", but tolerate
        // flat responses that only have a "content" key.
        int messageIdx = json.indexOf("\"message\"");
        int from = (messageIdx >= 0) ? messageIdx : 0;
        int contentIdx = json.indexOf("\"content\"", from);
        while (contentIdx >= 0) {
            int colon = json.indexOf(':', contentIdx);
            if (colon < 0) {
                return null;
            }
            int valueStart = colon + 1;
            while (valueStart < json.length() && json.charAt(valueStart) == ' ') {
                valueStart++;
            }
            if (valueStart < json.length() && json.charAt(valueStart) == '"') {
                int valueEnd = valueStart + 1;
                while (valueEnd < json.length()) {
                    char c = json.charAt(valueEnd);
                    if (c == '\\') {
                        valueEnd += 2; // skip the escaped character
                        continue;
                    }
                    if (c == '"') {
                        break;
                    }
                    valueEnd++;
                }
                if (valueEnd <= json.length()) {
                    return unescape(json.substring(valueStart + 1, Math.min(valueEnd, json.length())));
                }
            }
            // Non-string content (e.g. a content array chunk); try next.
            contentIdx = json.indexOf("\"content\"", contentIdx + 9);
        }
        return null;
    }

    /**
     * Escapes a string for safe embedding inside a JSON string.
     *
     * @param s the raw text
     * @return the JSON-escaped text
     */
    public static String escape(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') {
                sb.append("\\\"");
            } else if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\r') {
                sb.append("\\r");
            } else if (c == '\t') {
                sb.append("\\t");
            } else if (c < 0x20) {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Reverses basic JSON string escaping.
     *
     * @param s the escaped text
     * @return the raw text
     */
    public static String unescape(String s) {
        if (s == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(i + 1);
                if (next == 'n') {
                    sb.append('\n');
                    i += 2;
                } else if (next == 'r') {
                    sb.append('\r');
                    i += 2;
                } else if (next == 't') {
                    sb.append('\t');
                    i += 2;
                } else if (next == '"') {
                    sb.append('"');
                    i += 2;
                } else if (next == '\\') {
                    sb.append('\\');
                    i += 2;
                } else if (next == 'u' && i + 5 < s.length()) {
                    try {
                        sb.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16));
                        i += 6;
                    } catch (NumberFormatException nfe) {
                        sb.append(next);
                        i += 2;
                    }
                } else {
                    sb.append(next);
                    i += 2;
                }
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    /**
     * Appends one timestamped prompt/reply block to ai_log.txt.
     * Never throws: log failures must not break gameplay.
     *
     * @param prompt the prompt sent to the service
     * @param reply  the reply received (or failure description)
     */
    private void logToFile(String prompt, String reply) {
        BufferedWriter bw = null;
        try {
            bw = new BufferedWriter(new FileWriter(AI_LOG_FILE, true));
            bw.write("[" + LocalDateTime.now().format(TS) + "] PROMPT:");
            bw.newLine();
            bw.write(indent(prompt));
            bw.newLine();
            bw.write("[" + LocalDateTime.now().format(TS) + "] REPLY:");
            bw.newLine();
            bw.write(indent(reply));
            bw.newLine();
            bw.write("--------------------------------------------------");
            bw.newLine();
        } catch (IOException ioe) {
            // Logging is best-effort; ignore.
        } finally {
            if (bw != null) {
                try {
                    bw.close();
                } catch (IOException ioe2) {
                    // Ignore.
                }
            }
        }
    }

    /**
     * Indents every line of a text block for readable log files.
     *
     * @param s the text block
     * @return the indented block
     */
    private String indent(String s) {
        if (s == null) {
            return "(null)";
        }
        StringBuilder sb = new StringBuilder();
        String[] lines = s.split("\n");
        for (int i = 0; i < lines.length; i++) {
            sb.append("    ").append(lines[i]);
            if (i < lines.length - 1) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * Truncates text to a maximum length for error messages.
     *
     * @param s   the text
     * @param max maximum characters
     * @return the trimmed text
     */
    private String trimTo(String s, int max) {
        if (s == null || s.length() <= max) {
            return s == null ? "" : s;
        }
        return s.substring(0, max) + "...";
    }
}
