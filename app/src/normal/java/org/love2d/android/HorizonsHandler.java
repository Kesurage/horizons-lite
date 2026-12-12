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

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * AI handler — the quick, Gemini-only companion to the main assistant.
 *
 * Same sheet structure as HorizonsAi, deliberately simpler:
 * - one provider (Gemini API), one key, no agent tool loop
 * - three models: gemini-3.5-flash-lite (assets + web), gemma-4-26b-a4b-it
 *   and gemma-4-31b-it (error detection & code fixes)
 * - two tasks: Fix (find errors, propose concrete fixes as -- FILE: blocks)
 *   and Assets (inventory/organize game assets)
 * - optional web search via Gemini's google_search grounding (flash-lite)
 *
 * Every request carries the project tree, the open file and attachments as
 * context, so "check this for errors" works in one tap.
 */
final class HorizonsHandler {
    private HorizonsHandler() {}

    /** Bridges the handler into the current project. Implemented by Workspace. */
    interface Host {
        File projectRoot();
        String projectTree();
        String currentFilePath();
        String currentFileContent();
        /** Reads a file inside the project; null when unreadable. */
        String readProjectFile(String relPath);
        void writeProjectFile(String relPath, String content);
        /** Relative names of media/asset files in the project. */
        List<String> assetNames();
    }

    static final String[] MODELS = {
        "gemini-3.5-flash-lite", "gemma-4-26b-a4b-it", "gemma-4-31b-it"
    };
    static final String[] MODEL_LABELS = {
        "Gemini 3.5 Flash Lite", "Gemma 4 26B A4B IT", "Gemma 4 31B IT"
    };
    /** flash-lite handles assets + web search; the Gemmas fix and detect. */
    private static final boolean[] MODEL_WEB = { true, false, false };
    private static final int[] MODEL_DEFAULT_TASK = { 1, 0, 0 }; // assets, fix, fix

    static final int TASK_FIX = 0;
    static final int TASK_ASSETS = 1;
    private static final String[] TASK_LABELS = { "FIX", "ASSETS" };

    private static final String PREFS = "horizons_handler";
    private static final int HISTORY_MAX = 20;

    private static Activity activity;
    private static Host host;
    private static Dialog dialog;
    private static LinearLayout chatList;
    private static ScrollView chatScroll;
    private static LinearLayout emptyState;
    private static EditText input;
    private static TextView status;
    private static Button modelPill;
    private static Button taskPill;
    private static Button sendButton;
    private static LinearLayout settingsSheet;
    private static EditText keyField;
    private static CheckBox webBox;
    private static TextView keyDot;
    private static TextView webFlagView;

    private static String model = MODELS[0];
    private static int task = TASK_FIX;
    private static boolean running;
    private static volatile boolean stopRequested;
    private static final List<String[]> history = new ArrayList<>(); // {role, content}

    // ---------------------------------------------------------------- sheet
    static void show(Activity a, Host h) {
        if (a.isFinishing() || a.isDestroyed()) return;
        activity = a;
        host = h;
        android.content.SharedPreferences prefs = a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        model = prefs.getString("model", MODELS[0]);
        task = prefs.getInt("task", TASK_FIX);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(10), dp(10), dp(10), dp(8));
        body.setBackground(box(Workspace.COLOR_PANEL, 22, false));
        body.setClipToOutline(true);

        // header — title, task chip, settings (⚙), close (✕)
        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Handler", 17, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1f);
        titleLp.leftMargin = dp(6);
        head.addView(title, titleLp);
        head.addView(iconButton(taskLabel(), v -> cycleTask()), iconParams());
        head.addView(iconButton("⚙", v -> toggleSettings()), iconParams());
        head.addView(iconButton("✕", v -> dismiss()), iconParams());
        body.addView(head);

        // status strip: model pill · key dot · web flag
        LinearLayout strip = new LinearLayout(activity);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(dp(10), dp(4), dp(10), dp(4));
        strip.setBackground(box(Workspace.COLOR_FIELD, 10, false));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(-1, -2);
        stripLp.bottomMargin = dp(8);
        modelPill = smallButton(modelLabel(), Workspace.COLOR_FIELD);
        modelPill.setOnClickListener(v -> cycleModel());
        strip.addView(modelPill, new LinearLayout.LayoutParams(-2, -2));
        keyDot = text("", 11, Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(-2, -2);
        dotLp.leftMargin = dp(8);
        strip.addView(keyDot, dotLp);
        TextView spacer = new TextView(activity);
        strip.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        webFlagView = text(webSearchOn() ? "WEB" : "LOCAL", 10, Workspace.COLOR_MUTED);
        webFlagView.setTypeface(Typeface.DEFAULT_BOLD);
        webFlagView.setLetterSpacing(0.08f);
        strip.addView(webFlagView, new LinearLayout.LayoutParams(-2, -2));
        body.addView(strip, stripLp);

        // settings sheet — strictly the Gemini key + web search toggle
        settingsSheet = new LinearLayout(activity);
        settingsSheet.setOrientation(LinearLayout.VERTICAL);
        keyField = field("Gemini API key", true);
        settingsSheet.addView(keyField, rowParams());
        webBox = new CheckBox(activity);
        webBox.setText("Web search (Gemini 3.5 Flash Lite only)");
        webBox.setTextColor(Workspace.COLOR_MUTED);
        webBox.setTextSize(12);
        webBox.setChecked(prefs.getBoolean("web", false));
        settingsSheet.addView(webBox, rowParams());
        settingsSheet.setVisibility(View.GONE);
        body.addView(settingsSheet);

        // chat area
        chatList = new LinearLayout(activity);
        chatList.setOrientation(LinearLayout.VERTICAL);
        chatScroll = new ScrollView(activity);
        chatScroll.addView(chatList, new ViewGroup.LayoutParams(-1, -2));
        body.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        // welcome state
        emptyState = new LinearLayout(activity);
        emptyState.setOrientation(LinearLayout.VERTICAL);
        emptyState.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyState.setPadding(0, dp(36), 0, dp(36));
        TextView mark = text("◈", 40, Workspace.COLOR_FOLDER);
        mark.setGravity(Gravity.CENTER);
        emptyState.addView(mark);
        TextView welcome = text("What should I check?", 20, Workspace.COLOR_TEXT);
        welcome.setTypeface(Typeface.DEFAULT_BOLD);
        welcome.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-1, -2);
        wLp.topMargin = dp(12);
        emptyState.addView(welcome, wLp);
        TextView sub = text("FIX finds errors and proposes patches — ASSETS manages\n"
                + "your game files. Gemini key required (⚙).",
                12, Workspace.COLOR_MUTED);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
        sLp.topMargin = dp(8);
        emptyState.addView(sub, sLp);
        chatList.addView(emptyState);

        // session persists across reopen
        for (String[] m : history) bubble(m[0], m[1]);

        status = text("", 11, Workspace.COLOR_MUTED);
        body.addView(status, rowParams());

        // composer — attach (+), task pill, model handled in strip, send (↑)
        LinearLayout composer = new LinearLayout(activity);
        composer.setOrientation(LinearLayout.VERTICAL);
        composer.setPadding(dp(14), dp(10), dp(14), dp(12));
        composer.setBackground(box(Workspace.COLOR_FIELD, 18, true));
        input = new EditText(activity);
        input.setHint("Ask the handler…");
        input.setTextSize(15);
        input.setTextColor(Workspace.COLOR_TEXT);
        input.setHintTextColor(Workspace.COLOR_MUTED);
        input.setMaxLines(4);
        input.setBackground(null);
        input.setPadding(0, dp(2), 0, dp(8));
        composer.addView(input, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout rowIn = new LinearLayout(activity);
        rowIn.setOrientation(LinearLayout.HORIZONTAL);
        rowIn.setGravity(Gravity.BOTTOM);
        rowIn.addView(iconButton("+", v -> attachCurrentFile()), iconParams());
        taskPill = smallButton(taskLabel(), Workspace.COLOR_FIELD);
        taskPill.setOnClickListener(v -> cycleTask());
        LinearLayout.LayoutParams taskLp = new LinearLayout.LayoutParams(-2, dp(34));
        taskLp.leftMargin = dp(4);
        rowIn.addView(taskPill, taskLp);
        TextView spacer2 = new TextView(activity);
        rowIn.addView(spacer2, new LinearLayout.LayoutParams(0, 1, 1f));
        sendButton = smallButton("↑", Workspace.COLOR_FOLDER);
        sendButton.setTextSize(16);
        sendButton.setBackground(circle(Workspace.COLOR_FOLDER));
        sendButton.setOnClickListener(v -> {
            if (running) {
                stopRequested = true;
                sendButton.setEnabled(false);
                status.setText("stopping…");
            } else {
                send();
            }
        });
        rowIn.addView(sendButton, iconParams());
        composer.addView(rowIn, new LinearLayout.LayoutParams(-1, -2));
        body.addView(composer, rowParams());

        refreshStrip();
        String savedKey = prefs.getString("key_gemini", "");
        if (keyField.getText().toString().isEmpty() && !savedKey.isEmpty()) {
            keyField.setText(savedKey);
        }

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
            window.setLayout(Math.min(width - dp(16), dp(580)), (int) (height * 0.92f));
        }
    }

    static void dismiss() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        dialog = null;
    }

    // ---------------------------------------------------------------- tasks / models
    private static String taskLabel() {
        return task == TASK_ASSETS ? "ASSETS" : "FIX";
    }

    private static void cycleTask() {
        task = task == TASK_FIX ? TASK_ASSETS : TASK_FIX;
        // auto-pick the model that handles the task best
        model = MODELS[MODEL_DEFAULT_TASK[task == TASK_ASSETS ? 1 : 0]];
        prefs().edit().putInt("task", task).putString("model", model).apply();
        refreshStrip();
        bubble("system", task == TASK_ASSETS
                ? "ASSETS — inventory and organize your game files (flash-lite)."
                : "FIX — error detection and concrete patches (Gemma).");
    }

    private static void cycleModel() {
        int idx = modelIndex();
        model = MODELS[(idx + 1) % MODELS.length];
        prefs().edit().putString("model", model).apply();
        refreshStrip();
        bubble("system", MODEL_LABELS[modelIndex()]
                + (MODEL_WEB[modelIndex()]
                    ? " — handles assets, web search and quick fixes."
                    : " — tuned for error detection and code fixes."));
    }

    private static int modelIndex() {
        for (int i = 0; i < MODELS.length; i++) {
            if (MODELS[i].equals(model)) return i;
        }
        return 0;
    }

    private static String modelLabel() {
        return MODEL_LABELS[modelIndex()];
    }

    private static boolean webSearchOn() {
        return webBox != null && webBox.isChecked() && MODEL_WEB[modelIndex()];
    }

    private static void refreshStrip() {
        modelPill.setText(modelLabel());
        taskPill.setText(taskLabel());
        boolean keyed = !prefs().getString("key_gemini", "").trim().isEmpty();
        keyDot.setText(keyed ? "● keyed" : "○ no key");
        keyDot.setTextColor(keyed ? Workspace.COLOR_IMAGE : Workspace.COLOR_DANGER);
        if (webFlagView != null) {
            webFlagView.setText(webSearchOn() ? "WEB" : "LOCAL");
        }
    }

    private static android.content.SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    private static void toggleSettings() {
        settingsSheet.setVisibility(settingsSheet.getVisibility() == View.VISIBLE
                ? View.GONE : View.VISIBLE);
    }

    private static void attachCurrentFile() {
        if (host == null) return;
        String path = host.currentFilePath();
        String content = host.currentFileContent();
        if (content == null) {
            bubble("system", "No file is open in the editor.");
            return;
        }
        history.add(new String[]{"user", "[Attached file " + path + "]\n" + content});
        bubble("user", "📎 attached " + path);
    }

    // ---------------------------------------------------------------- prompts
    private static String systemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append("You are the Horizon-Lite handler: a fast, precise Gemini-only ")
          .append("assistant inside a Lua/LÖVE game studio for Android.\n");
        if (task == TASK_ASSETS) {
            sb.append("TASK: asset management. Inventory the project's media files ")
              .append("(sprites, audio, fonts), point out missing/unused/oversized ones, ")
              .append("suggest naming and folder organization, and give love.graphics/love.audio ")
              .append("loading snippets when useful.\n");
        } else {
            sb.append("TASK: error detection and fixing. Read the provided Lua/LÖVE code, ")
              .append("find syntax errors, nil-index risks, wrong LÖVE API usage (LÖVE 11.5, ")
              .append("LuaJIT 5.1 — no Lua 5.2+ syntax), logic bugs and performance traps. ")
              .append("List each issue as: file — line-ish location — what is wrong — how to fix. ")
              .append("When a file needs changes, output complete corrected files using ")
              .append("`-- FILE: <relative/path>` blocks so they can be applied in one tap.\n");
        }
        sb.append("Be short and concrete. No preamble.\n\n");
        sb.append("PROJECT TREE:\n").append(host != null ? host.projectTree() : "(none)").append('\n');
        if (host != null) {
            List<String> assets = host.assetNames();
            if (!assets.isEmpty()) {
                sb.append("\nASSET FILES:\n");
                for (String asset : assets) sb.append("- ").append(asset).append('\n');
            }
            String current = host.currentFileContent();
            if (current != null) {
                sb.append("\nOPEN FILE ").append(host.currentFilePath()).append(":\n")
                  .append(truncate(current, 12000)).append('\n');
            }
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- send
    private static void send() {
        final String question = input.getText().toString().trim();
        if (question.isEmpty() || running) return;
        final String apiKey = keyField.getText().toString().trim();
        if (apiKey.isEmpty()) {
            bubble("system", "⚠ The handler needs a Gemini API key — tap ⚙ to add one. "
                    + "It works strictly with Gemini.");
            return;
        }
        final boolean web = webSearchOn();
        prefs().edit().putString("key_gemini", apiKey)
                .putBoolean("web", webBox.isChecked()).apply();
        refreshStrip();

        input.setText("");
        chatList.removeView(emptyState);
        bubble("user", question);
        running = true;
        stopRequested = false;
        lastUserQuestion = question;
        sendButton.setEnabled(true);
        sendButton.setText("■");
        status.setText("checking with " + modelLabel() + " …");

        final List<String[]> convo = new ArrayList<>(history);
        new Thread(() -> {
            try {
                String reply = callGemini(apiKey, question, web);
                if (stopRequested) throw new InterruptedException("stopped");
                finishReply(reply);
            } catch (final Exception e) {
                final String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                ui(() -> {
                    running = false;
                    sendButton.setEnabled(true);
                    sendButton.setText("↑");
                    if (stopRequested) {
                        status.setText("stopped");
                        bubble("system", "Stopped — the reply was discarded.");
                    } else {
                        status.setText("request failed");
                        bubble("system", "⚠ " + msg
                                + "\nCheck the Gemini key in ⚙ and that the device is online.");
                    }
                });
            }
        }, "horizons-handler").start();
    }

    private static void finishReply(String reply) {
        if (reply == null || reply.trim().isEmpty()) {
            ui(() -> {
                running = false;
                sendButton.setEnabled(true);
                sendButton.setText("↑");
                status.setText("empty reply");
            });
            return;
        }
        history.add(new String[]{"user", lastUserQuestion});
        history.add(new String[]{"assistant", reply});
        while (history.size() > HISTORY_MAX) history.remove(0);
        ui(() -> {
            running = false;
            sendButton.setEnabled(true);
            sendButton.setText("↑");
            status.setText("done — " + modelLabel());
            bubble("assistant", reply);
            List<String[]> files = HorizonsAi.parseFileBlocks(reply);
            if (!files.isEmpty()) addApplyButtons(files);
        });
    }

    private static String lastUserQuestion;

    /** One-shot Gemini API call. Gemma models get no system role and no tools. */
    private static String callGemini(String apiKey, String question, boolean web)
            throws Exception {
        boolean gemma = model.startsWith("gemma");
        JSONObject body = new JSONObject();
        JSONArray contents = new JSONArray();
        for (String[] m : history) {
            if (!m[0].equals("user") && !m[0].equals("assistant")) continue;
            JSONObject turn = new JSONObject();
            turn.put("role", m[0].equals("user") ? "user" : "model");
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("text", truncate(m[1], 6000)));
            turn.put("parts", parts);
            contents.put(turn);
        }
        JSONObject userTurn = new JSONObject();
        userTurn.put("role", "user");
        JSONArray userParts = new JSONArray();
        userParts.put(new JSONObject().put("text", gemma
                ? systemPrompt() + "\n\nUSER REQUEST:\n" + question
                : question));
        userTurn.put("parts", userParts);
        contents.put(userTurn);
        body.put("contents", contents);
        if (!gemma) {
            body.put("systemInstruction", new JSONObject().put(
                    "parts", new JSONArray().put(new JSONObject().put("text", systemPrompt()))));
            if (web) {
                body.put("tools", new JSONArray().put(new JSONObject().put("google_search", new JSONObject())));
            }
        }

        HttpURLConnection conn = (HttpURLConnection) new URL(
                "https://generativelanguage.googleapis.com/v1beta/models/" + model
                        + ":generateContent?key=" + apiKey).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(180000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        OutputStream os = conn.getOutputStream();
        os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        os.close();
        int code = conn.getResponseCode();
        java.io.InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (stream != null) {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append('\n');
            reader.close();
        }
        if (code >= 400) {
            throw new Exception("HTTP " + code + ": "
                    + sb.substring(0, Math.min(220, sb.length())));
        }
        JSONObject json = new JSONObject(sb.toString());
        StringBuilder out = new StringBuilder();
        try {
            JSONArray parts = json.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts");
            for (int i = 0; i < parts.length(); i++) {
                String t = parts.getJSONObject(i).optString("text", "");
                if (!t.isEmpty()) {
                    if (out.length() > 0) out.append('\n');
                    out.append(t);
                }
            }
        } catch (Exception ignored) {
        }
        return out.toString();
    }

    /** Apply buttons for -- FILE: blocks the handler proposed. */
    private static void addApplyButtons(final List<String[]> files) {
        for (final String[] entry : files) {
            Button apply = smallButton("Apply " + entry[0], Workspace.COLOR_IMAGE);
            apply.setOnClickListener(v -> {
                if (host == null) return;
                host.writeProjectFile(entry[0], entry[1]);
                apply.setEnabled(false);
                apply.setText("✓ " + entry[0]);
            });
            LinearLayout wrap = new LinearLayout(activity);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding(dp(6), dp(2), dp(6), dp(2));
            wrap.addView(apply, new LinearLayout.LayoutParams(-1, dp(34)));
            chatList.addView(wrap);
        }
        chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    // ---------------------------------------------------------------- ui helpers
    private static void ui(Runnable r) {
        activity.runOnUiThread(r);
    }

    private static void status(String s) {
        ui(() -> status.setText(s));
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "\n…(truncated)";
    }

    private static void bubble(String role, String content) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(-1, -2);
        wrapLp.topMargin = dp(8);
        TextView text = new TextView(activity);
        String label = role.equals("user") ? "you" : role.equals("assistant") ? "handler" : "·";
        text.setText(role.equals("system") ? content : label + "\n" + content);
        text.setTextSize(12.5f);
        text.setTextColor(role.equals("user") ? Workspace.COLOR_TEXT : Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, -2);
        if (role.equals("user")) bLp.leftMargin = dp(28);
        if (role.equals("assistant")) bLp.rightMargin = dp(28);
        text.setBackground(box(role.equals("user") ? Workspace.COLOR_FOLDER : Workspace.COLOR_FIELD,
                12, role.equals("assistant")));
        text.setPadding(dp(12), dp(10), dp(12), dp(10));
        wrap.addView(text, bLp);
        chatList.addView(wrap, wrapLp);
        chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private static TextView text(String s, int size, int color) {
        TextView v = new TextView(activity);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private static EditText field(String hint, boolean password) {
        EditText v = new EditText(activity);
        v.setHint(hint);
        v.setTextSize(14);
        v.setTextColor(Workspace.COLOR_TEXT);
        v.setHintTextColor(Workspace.COLOR_MUTED);
        if (password) {
            v.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        v.setBackground(box(Workspace.COLOR_FIELD, 10, false));
        v.setPadding(dp(12), dp(10), dp(12), dp(10));
        return v;
    }

    private static LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6);
        return lp;
    }

    private static TextView iconButton(String glyph, View.OnClickListener listener) {
        TextView v = new TextView(activity);
        v.setText(glyph);
        v.setTextSize(14);
        v.setTextColor(Workspace.COLOR_MUTED);
        v.setGravity(Gravity.CENTER);
        v.setBackground(box(Workspace.COLOR_FIELD, 10, false));
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(listener);
        return v;
    }

    private static LinearLayout.LayoutParams iconParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
        lp.leftMargin = dp(2);
        lp.rightMargin = dp(2);
        return lp;
    }

    private static Button smallButton(String label, int color) {
        Button v = new Button(activity);
        v.setText(label);
        v.setAllCaps(false);
        v.setTextSize(12);
        v.setTextColor(color);
        v.setBackground(box(Workspace.COLOR_FIELD, 12, false));
        v.setPadding(dp(12), 0, dp(12), 0);
        v.setStateListAnimator(null);
        return v;
    }

    private static GradientDrawable box(int color, float radius, boolean stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke) {
            d.setStroke(dp(1), Workspace.COLOR_BORDER);
        }
        return d;
    }

    private static GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setShape(GradientDrawable.OVAL);
        return d;
    }

    private static int dp(float value) {
        return Math.round(value * android.content.res.Resources.getSystem().getDisplayMetrics().density);
    }
}
