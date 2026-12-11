package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Horizons-Lite AI assistant — BYOK (bring your own key).
 * Keys live only in this device's SharedPreferences and requests go straight
 * from the app to the chosen provider.
 *
 * TALK mode answers questions about LÖVE and the horizons framework.
 * BUILD mode is an agent: the reply contains "-- FILE: path" blocks that the
 * app can write into the project (automatically with full access enabled).
 */
final class HorizonsAi {
    private HorizonsAi() {}

    /** Bridges the assistant into the current project. Implemented by Workspace. */
    interface Host {
        File projectRoot();
        DirectSafStorage storage();
        String projectTree();
        String currentFilePath();
        String currentFileContent();
        void writeProjectFile(String relPath, String content);
    }

    // ---------------------------------------------------------------- providers
    private static final String[] PROVIDER_IDS = {
        "deepseek", "gemini", "glm", "openrouter", "ollama", "custom"
    };
    private static final String[] PROVIDER_NAMES = {
        "DeepSeek", "Google Gemini", "GLM (Z.ai)", "OpenRouter (free)", "Ollama (local)", "Custom URL"
    };
    private static final String[] PROVIDER_MODELS = {
        "deepseek-chat", "gemini-2.0-flash", "glm-4.5-flash",
        "meta-llama/llama-3.3-70b-instruct:free", "qwen2.5:7b", ""
    };
    private static final boolean[] PROVIDER_NEEDS_KEY = { true, true, true, true, false, true };

    private static final String PREFS = "horizons_ai";
    private static final String KEY_MODE = "mode";
    private static final String KEY_PROVIDER = "provider";
    private static final String KEY_LETHAL = "lethal";

    private static final int HISTORY_MAX = 12;

    // ---------------------------------------------------------------- UI state
    private static Activity activity;
    private static Host host;
    private static Dialog dialog;
    private static LinearLayout chatList;
    private static ScrollView chatScroll;
    private static EditText input;
    private static TextView status;
    private static TextView providerLabel;
    private static EditText keyField;
    private static EditText modelField;
    private static EditText urlField;
    private static CheckBox lethalBox;
    private static TextView modeBadge;
    private static Button modeButton;
    private static Button sendButton;

    private static String provider = "deepseek";
    private static String mode = "talk";
    private static final List<String[]> history = new ArrayList<>(); // {role, content}

    // ---------------------------------------------------------------- sheet
    static Dialog show(Activity a, Host h) {
        activity = a;
        host = h;
        android.content.SharedPreferences prefs = a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        provider = prefs.getString(KEY_PROVIDER, "deepseek");
        mode = prefs.getString(KEY_MODE, "talk");

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(20), dp(20), dp(16));
        body.setBackground(box(Workspace.COLOR_PANEL, 18, false));
        body.setClipToOutline(true);

        // header
        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = text("HORIZONS-LITE", 10, Workspace.COLOR_FOLDER);
        brand.setLetterSpacing(0.18f);
        head.addView(brand);
        TextView spacer = new TextView(activity);
        LinearLayout.LayoutParams stretch = new LinearLayout.LayoutParams(0, 1, 1f);
        head.addView(spacer, stretch);
        TextView close = text("✕", 16, Workspace.COLOR_MUTED);
        close.setClickable(true);
        close.setPadding(dp(10), dp(4), dp(10), dp(4));
        head.addView(close);
        body.addView(head);

        TextView title = text("AI assistant", 20, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, dp(8), 0, 0);
        body.addView(title);
        TextView sub = text("BYOK — your key stays on this device. Talk asks, Build writes files.",
                12, Workspace.COLOR_MUTED);
        sub.setPadding(0, dp(4), 0, 0);
        body.addView(sub);

        // provider + mode row
        LinearLayout row1 = new LinearLayout(activity);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        providerLabel = text("", 13, Workspace.COLOR_TEXT);
        providerLabel.setTypeface(Typeface.DEFAULT_BOLD);
        providerLabel.setClickable(true);
        providerLabel.setOnClickListener(v -> cycleProvider());
        row1.addView(providerLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        modeButton = smallButton(mode.equals("build") ? "BUILD" : "TALK",
                mode.equals("build") ? Workspace.COLOR_DANGER : Workspace.COLOR_FOLDER);
        modeButton.setOnClickListener(v -> setMode(mode.equals("talk") ? "build" : "talk"));
        row1.addView(modeButton, new LinearLayout.LayoutParams(-2, dp(32)));
        body.addView(row1, rowParams());

        // key + model + optional url
        keyField = field("API key (for " + providerLabel() + ")", true);
        body.addView(keyField, rowParams());
        modelField = field("Model id (" + modelFor(provider) + ")", false);
        body.addView(modelField, rowParams());
        urlField = field("Base URL (https://…/v1)", false);
        urlField.setVisibility(provider.equals("custom") ? View.VISIBLE : View.GONE);
        body.addView(urlField, rowParams());

        lethalBox = new CheckBox(activity);
        lethalBox.setText("Full access — agent writes files without asking");
        lethalBox.setTextColor(Workspace.COLOR_MUTED);
        lethalBox.setTextSize(12);
        lethalBox.setChecked(prefs.getBoolean(KEY_LETHAL, false));
        body.addView(lethalBox, rowParams());

        // chat area
        chatList = new LinearLayout(activity);
        chatList.setOrientation(LinearLayout.VERTICAL);
        chatScroll = new ScrollView(activity);
        chatScroll.addView(chatList, new ViewGroup.LayoutParams(-1, -2));
        body.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        status = text("Pick a provider, paste its key, ask anything.", 11, Workspace.COLOR_MUTED);
        body.addView(status, rowParams());

        // input row
        LinearLayout rowIn = new LinearLayout(activity);
        rowIn.setOrientation(LinearLayout.HORIZONTAL);
        rowIn.setGravity(Gravity.BOTTOM);
        input = new EditText(activity);
        input.setHint("Ask about LÖVE, or describe the game to build…");
        input.setTextSize(13);
        input.setTextColor(Workspace.COLOR_TEXT);
        input.setHintTextColor(Workspace.COLOR_MUTED);
        input.setMaxLines(4);
        input.setBackground(box(Workspace.COLOR_FIELD, 10, true));
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        rowIn.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        sendButton = smallButton("Send", Workspace.COLOR_FOLDER);
        sendButton.setOnClickListener(v -> send());
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(-2, -2);
        sendLp.leftMargin = dp(8);
        rowIn.addView(sendButton, sendLp);
        body.addView(rowIn, rowParams());

        close.setOnClickListener(v -> dismiss());
        restoreKey();

        dialog = new CodeLoveNotice.HostDialog(activity);
        dialog.setContentView(body);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.6f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            android.graphics.Rect visible = new android.graphics.Rect();
            activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
            int width = visible.width() > 0 ? visible.width() : activity.getResources().getDisplayMetrics().widthPixels;
            int height = visible.height() > 0 ? visible.height() : activity.getResources().getDisplayMetrics().heightPixels;
            window.setLayout(Math.min(width - dp(24), dp(560)), (int) (height * 0.86f));
        }
        refreshProviderUi();
        bubble("system", mode.equals("build")
                ? "Build mode: describe the game — I'll write the files."
                : "Talk mode: ask anything about LÖVE or your project.");
        return dialog;
    }

    static void dismiss() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    // ---------------------------------------------------------------- behavior
    private static void setMode(String m) {
        mode = m;
        prefs().edit().putString(KEY_MODE, m).apply();
        modeButton.setText(m.toUpperCase());
        int bg = m.equals("build") ? Workspace.COLOR_DANGER : Workspace.COLOR_FOLDER;
        modeButton.setBackground(box(bg, 8, false));
        bubble("system", m.equals("build")
                ? "Build mode ON — describe what to build. I answer with -- FILE: blocks."
                : "Talk mode ON — I explain, you code.");
    }

    private static void cycleProvider() {
        int idx = 0;
        for (int i = 0; i < PROVIDER_IDS.length; i++) {
            if (PROVIDER_IDS[i].equals(provider)) { idx = i; break; }
        }
        provider = PROVIDER_IDS[(idx + 1) % PROVIDER_IDS.length];
        prefs().edit().putString(KEY_PROVIDER, provider).apply();
        refreshProviderUi();
    }

    private static void refreshProviderUi() {
        providerLabel.setText(providerLabel() + "  ▸");
        keyField.setHint(PROVIDER_NEEDS_KEY[index()] ? "API key (" + providerLabel() + ")" : "no key needed (local)");
        modelField.setHint("Model id (" + modelFor(provider) + ")");
        urlField.setVisibility(provider.equals("custom") ? View.VISIBLE : View.GONE);
        restoreKey();
    }

    private static int index() {
        for (int i = 0; i < PROVIDER_IDS.length; i++) {
            if (PROVIDER_IDS[i].equals(provider)) return i;
        }
        return 0;
    }

    private static String providerLabel() {
        return PROVIDER_NAMES[index()];
    }

    private static String modelFor(String p) {
        return PROVIDER_MODELS[index()];
    }

    private static android.content.SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    private static void restoreKey() {
        String key = prefs().getString("key_" + provider, "");
        keyField.setText(key);
        String model = prefs().getString("model_" + provider, "");
        modelField.setText(model);
        String url = prefs().getString("url_" + provider, "");
        urlField.setText(url);
    }

    private static void send() {
        final String question = input.getText().toString().trim();
        if (question.isEmpty()) return;
        final String apiKey = keyField.getText().toString().trim();
        final String model = modelField.getText().toString().trim().isEmpty()
                ? modelFor(provider) : modelField.getText().toString().trim();
        final String customUrl = urlField.getText().toString().trim();
        final boolean lethal = lethalBox.isChecked();
        prefs().edit().putString("key_" + provider, apiKey)
                .putString("model_" + provider, modelField.getText().toString().trim())
                .putString("url_" + provider, customUrl)
                .putBoolean(KEY_LETHAL, lethal).apply();

        input.setText("");
        bubble("user", question);
        sendButton.setEnabled(false);
        status.setText("thinking with " + providerLabel() + " …");

        final String sys = buildSystemPrompt();
        final List<String[]> convo = new ArrayList<>(history);
        new Thread(() -> {
            String fetched;
            String failure = null;
            try {
                fetched = callProvider(sys, convo, question, apiKey, model, customUrl);
            } catch (Exception e) {
                fetched = null;
                failure = e.getMessage() == null ? e.toString() : e.getMessage();
                final String msg = failure;
                ui(() -> {
                    status.setText("request failed");
                    bubble("system", "⚠ " + msg
                            + "\nCheck key/model — and that the device is online (or the local server is running).");
                });
            }
            if (fetched == null) { ui(() -> sendButton.setEnabled(true)); return; }
            final String reply = fetched;
            history.add(new String[]{"user", question});
            history.add(new String[]{"assistant", reply});
            while (history.size() > HISTORY_MAX) history.remove(0);
            ui(() -> {
                sendButton.setEnabled(true);
                status.setText("done — " + providerLabel() + " · " + model);
                bubble("assistant", reply);
                if (mode.equals("build")) handleBuildReply(reply, lethal);
            });
        }, "horizons-ai").start();
    }

    private static void handleBuildReply(String reply, boolean lethal) {
        List<String[]> blocks = parseFileBlocks(reply);
        if (blocks.isEmpty()) {
            bubble("system", "No -- FILE: blocks found — ask me to write the code.");
            return;
        }
        StringBuilder list = new StringBuilder();
        for (String[] b : blocks) list.append("  ").append(b[0]).append("  (").append(b[1].length()).append(" b)\n");
        if (lethal && host != null) {
            for (String[] b : blocks) host.writeProjectFile(b[0], b[1]);
            bubble("system", "Full access: wrote " + blocks.size() + " file(s):\n" + list + "Opened main file in the editor.");
        } else {
            bubble("system", "Proposed " + blocks.size() + " file(s):\n" + list + "Enable Full access to apply automatically.");
            // one Apply button per block
            for (final String[] b : blocks) {
                Button apply = smallButton("Apply " + b[0], Workspace.COLOR_FOLDER);
                apply.setOnClickListener(v -> {
                    if (host != null) host.writeProjectFile(b[0], b[1]);
                    apply.setEnabled(false);
                    apply.setText("✓ " + b[0]);
                });
                LinearLayout wrap = new LinearLayout(activity);
                wrap.setOrientation(LinearLayout.VERTICAL);
                wrap.setPadding(dp(6), dp(2), dp(6), dp(2));
                wrap.addView(apply, new LinearLayout.LayoutParams(-1, dp(34)));
                chatList.addView(wrap);
                chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
            }
        }
    }

    private static final java.util.regex.Pattern FILE_BLOCK =
            java.util.regex.Pattern.compile("--\\s*FILE:\\s*([^\\n]+)\\n");

    static List<String[]> parseFileBlocks(String reply) {
        List<String[]> out = new ArrayList<>();
        java.util.regex.Matcher m = FILE_BLOCK.matcher(reply);
        while (m.find()) {
            String path = m.group(1).trim();
            int start = m.end();
            int next = reply.indexOf("-- FILE:", start);
            int fence = reply.indexOf("```", start);
            int end = reply.length();
            if (next >= 0 && (fence < 0 || next < fence)) end = next;
            else if (fence >= 0) end = fence;
            String content = reply.substring(start, end);
            content = content.replaceAll("```[a-z]*\\n?", "").trim();
            if (!content.endsWith("\n")) content += "\n";
            if (path.contains("..")) continue; // stay inside the project
            out.add(new String[]{path, content + "\n"});
        }
        return out;
    }

    // ---------------------------------------------------------------- prompt
    private static String FRAMEWORK_DOC = String.join("\n",
        "HORIZONS-LITE ENGINE REFERENCE (LÖVE 11.5 on Android, LuaJIT 5.1 — avoid Lua 5.2+ only syntax)",
        "main.lua calls hz.boot{start=\"game.scenes.world\", seed=N}, hz.update(dt), hz.draw(), hz.keypressed/keyreleased, hz.pointer_down/up/move, hz.touch_*.",
        "lib/horizons exposes:",
        "- hz.Node: Godot-style node. Node.new(name); fields children/parent/active/dead. Override init(), ready(), process(dt), draw(), on_key(key), on_pointer_down/up/move(x,y,istouch). tree:add(child), tree:remove(child), node:kill().",
        "- Subclass: local E = setmetatable({}, {__index = hz.Node}); E.__index = E; function E.new(...) local self = Node.new(\"e\") setmetatable(self, E) ... end; return E. Scene requires it with require(\"game.entities.name\").",
        "- hz.scenes.define(\"game.scenes.name\", builder) in game/scenes/*.lua; builder returns root Node; hz.scenes.switch_to(\"game.scenes.x\") between scenes.",
        "- hz.make_world{seed=} chunked infinite world: fields tile_size 32, chunk_size 16, load_radius 2, day_time 0..1, day_count, overrides; :update(px,py) streams spawns via on_spawn(spawn{entity,x,y,key}) / on_despawn; :tile_at(wx,wy), :is_blocked (water), :mark_harvested(key), :serialize().",
        "- hz.Camera: follow(target,dt,speed), apply()/unset() around world drawing, to_world(sx,sy), shake(power,time).",
        "- hz.items: data/items/*.lua auto-registered {id,name,stack,color,food?}; hz.items.get(id).",
        "- hz.Inventory.new(slots): add(id,n) returns added, consume_selected(n), selected_item(), select(i), serialize/deserialize.",
        "- hz.input: actions from input/input_bindings.lua (move_up/down/left/right, action, eat, run, pause, slot_1..8): is_down(action), pressed(action).",
        "- hz.render: draw_tile, draw_chunk(chunk, world, painter), draw_ambient(day_time,w,h), draw_shadow(x,y,r), TILES colors.",
        "- hz.save.write{world=,inventory=,player=}, hz.save.read(), hz.save.clear().",
        "- hz.util: hash01(x,y,seed), noise01, clamp, lerp, distance, serialize/deserialize.",
        "Project layout (Defold-style): main.lua, conf.lua, game.project, game/entities/*, game/scenes/*, game/world/biomes.lua, game/ui/*, data/items/*, data/config/balance.lua, lib/horizons/*, input/input_bindings.lua.",
        "Entities stream in around the player from biome scatter rules; harvested keys persist via world overrides.",
        "Drawing is LÖVE 11 API: love.graphics.setColor(0-255), rectangle/circle/arc/line/polygon/points, print/printf, newFont/setFont; images only from uploaded assets via love.graphics.newImage(\"file.png\").",
        "Physics/audio/shaders are stubs — design without them.");

    private static String buildSystemPrompt() {
        if (mode.equals("talk")) {
            return FRAMEWORK_DOC + "\n\nYou are the Horizons-Lite assistant. Answer concisely with real, complete Lua code in fenced blocks. The user is on a phone.";
        }
        return FRAMEWORK_DOC + "\n\nBUILD MODE: You modify the user's game project. For every file you create or change, output a fenced lua block that starts with a line '-- FILE: <relative/path.lua>' followed by the COMPLETE file content. Keep main.lua as the entry (it already calls hz.boot). Use only the project layout above; add new entities under game/entities, scenes under game/scenes, items under data/items, generation rules into game/world/biomes.lua. Explain briefly BEFORE the code what you are building and after the code what to try. No physics/audio/shaders."
                + "\n\nPROJECT TREE:\n" + (host != null ? host.projectTree() : "(unknown)")
                + "\n\nCURRENT FILE " + (host != null ? host.currentFilePath() : "") + ":\n"
                + (host != null && host.currentFileContent() != null ? host.currentFileContent() : "(none)");
    }

    // ---------------------------------------------------------------- http
    private static String callProvider(String sys, List<String[]> convo,
                                       String question, String apiKey,
                                       String model, String customUrl) throws Exception {
        if (provider.equals("gemini")) return callGemini(sys, convo, question, apiKey, model);
        return callOpenAiStyle(sys, convo, question, apiKey, model, customUrl);
    }

    private static String endpointFor(String customUrl) {
        switch (provider) {
            case "deepseek": return "https://api.deepseek.com/chat/completions";
            case "glm": return "https://api.z.ai/api/paas/v4/chat/completions";
            case "openrouter": return "https://openrouter.ai/api/v1/chat/completions";
            case "ollama": return "http://localhost:11434/v1/chat/completions";
            default: return customUrl; // custom provider: user supplies full endpoint
        }
    }

    private static String callOpenAiStyle(String sys, List<String[]> convo,
                                          String question, String apiKey,
                                          String model, String customUrl) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", model);
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", sys));
        for (String[] m : convo) {
            messages.put(new JSONObject().put("role", m[0]).put("content", m[1]));
        }
        messages.put(new JSONObject().put("role", "user").put("content", question));
        body.put("messages", messages);
        body.put("temperature", 0.6);

        HttpURLConnection conn = open(endpointFor(customUrl));
        if (!apiKey.isEmpty()) conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        return postAndRead(conn, body);
    }

    private static String callGemini(String sys, List<String[]> convo,
                                     String question, String apiKey, String model) throws Exception {
        JSONObject body = new JSONObject();
        JSONObject sysPart = new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys)));
        body.put("system_instruction", sysPart);
        JSONArray contents = new JSONArray();
        for (String[] m : convo) {
            contents.put(new JSONObject()
                    .put("role", m[0].equals("assistant") ? "model" : "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", m[1]))));
        }
        contents.put(new JSONObject().put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", question))));
        body.put("contents", contents);

        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model
                + ":generateContent?key=" + apiKey;
        HttpURLConnection conn = open(url);
        return postAndRead(conn, body);
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(180000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        return conn;
    }

    private static String postAndRead(HttpURLConnection conn, JSONObject body) throws Exception {
        OutputStream os = conn.getOutputStream();
        os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        os.close();
        int code = conn.getResponseCode();
        java.io.InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (stream != null) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append('\n');
            reader.close();
        }
        String raw = sb.toString();
        if (code >= 400) throw new Exception("HTTP " + code + ": " + raw.substring(0, Math.min(200, raw.length())));

        JSONObject json = new JSONObject(raw);
        if (provider.equals("gemini")) {
            return json.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                    .getString("text");
        }
        if (provider.equals("ollama")) {
            // /v1/chat/completions is OpenAI-style; plain /api/chat would differ
            return json.getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content");
        }
        return json.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content");
    }

    // ---------------------------------------------------------------- ui helpers
    private static void ui(Runnable r) {
        activity.runOnUiThread(r);
    }

    private static void bubble(String role, String content) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(-1, -2);
        wrapLp.topMargin = dp(8);
        TextView text = new TextView(activity);
        String label = role.equals("user") ? "you" : role.equals("assistant") ? "AI" : "·";
        text.setText(role.equals("system") ? content : label + "\n" + content);
        text.setTextSize(12.5f);
        text.setTextColor(role.equals("user") ? Workspace.COLOR_TEXT : Workspace.COLOR_MUTED);
        text.setBackground(box(role.equals("user") ? Workspace.COLOR_FOLDER : Workspace.COLOR_FIELD, 10, role.equals("assistant")));
        text.setPadding(dp(10), dp(8), dp(10), dp(8));
        wrap.addView(text, new LinearLayout.LayoutParams(-1, -2));
        chatList.addView(wrap, wrapLp);
        chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private static Button smallButton(String label, int accent) {
        Button b = new Button(activity, null, 0);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Workspace.COLOR_TEXT);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setBackground(box(accent, 8, false));
        return b;
    }

    private static EditText field(String hint, boolean password) {
        EditText f = new EditText(activity);
        f.setHint(hint);
        f.setTextSize(13);
        f.setTextColor(Workspace.COLOR_TEXT);
        f.setHintTextColor(Workspace.COLOR_MUTED);
        f.setSingleLine(true);
        if (password) {
            f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        f.setBackground(box(Workspace.COLOR_FIELD, 10, true));
        f.setPadding(dp(12), dp(8), dp(12), dp(8));
        return f;
    }

    private static LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        return lp;
    }

    private static TextView text(String value, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        return view;
    }

    private static GradientDrawable box(int color, int radius, boolean border) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        if (border) bg.setStroke(Math.max(1, dp(1)), Workspace.COLOR_BORDER);
        return bg;
    }

    private static int dp(float size) {
        return Math.round(size * activity.getResources().getDisplayMetrics().density);
    }
}
