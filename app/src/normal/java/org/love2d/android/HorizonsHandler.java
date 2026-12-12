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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * AI handler — the everyday chat line of the Horizon-Lite AI. Same functions
 * as the main agent (talk, file reads, -- FILE: writes, framework knowledge,
 * web search) but optimized into a lighter, Gemini-only call:
 *
 * - strictly one provider (Gemini API key required — the ⚙ sheet has only
 *   the key, the web-search toggle and the model list)
 * - task chips: TALK (generic multi-task agent) / FIX (error detection +
 *   patches) / ASSETS (asset management)
 * - model list is user-editable: ships with gemini-3.5-flash-lite,
 *   gemma-4-26b-a4b-it and gemma-4-31b-it; any Gemini model id can be added,
 *   and the MODELS sheet shows what each model can do
 * - replies may request files with `READ: <path>` lines — the handler reads
 *   them from the project and continues the call (up to 3 rounds)
 * - `-- FILE:` blocks get one-tap Apply buttons like the agent
 *
 * Separate chat session from the main agent; both share the engine knowledge
 * (HorizonsAi.frameworkDoc) and the patch parser (HorizonsAi.parseFileBlocks).
 */
final class HorizonsHandler {
    private HorizonsHandler() {}

    /** Bridges the handler into the current project. Implemented by Workspace. */
    interface Host {
        File projectRoot();
        String projectTree();
        String currentFilePath();
        String currentFileContent();
        String readProjectFile(String relPath);
        /** Writes into the project (SAF-aware); false = write failed. */
        boolean writeProjectFile(String relPath, String content);
        /** Opens the system picker, delivers (relative path, content). */
        void pickFile(java.util.function.BiConsumer<String, String> onFile);
        List<String> assetNames();
    }

    static final String[] DEFAULT_MODELS = {
        "gemini-3.5-flash-lite", "gemma-4-26b-a4b-it", "gemma-4-31b-it"
    };
    static final int TASK_TALK = 0;
    static final int TASK_FIX = 1;
    static final int TASK_ASSETS = 2;
    static final int TASK_AUTO = 3;
    private static final String[] TASK_LABELS = {"TALK", "FIX", "ASSETS", "AUTO"};
    private static final String PREFS = "horizons_handler";
    private static final int HISTORY_MAX = 24;
    private static final int READ_ROUNDS_MAX = 3;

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
    private static TextView webFlag;
    private static LinearLayout modelList;

    private static String model;
    private static int task = TASK_TALK;
    private static boolean running;
    private static volatile boolean stopRequested;
    private static final List<String[]> history = new ArrayList<>();
    private static String lastQuestion;
    private static Dialog modelSheet;

    // ---------------------------------------------------------------- sheet
    static void show(Activity a, Host h) {
        if (a.isFinishing() || a.isDestroyed()) return;
        activity = a;
        host = h;
        android.content.SharedPreferences prefs = prefs();
        model = prefs.getString("model", DEFAULT_MODELS[0]);
        if (!modelIds().contains(model)) model = DEFAULT_MODELS[0];
        task = prefs.getInt("task", TASK_TALK);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(10), dp(10), dp(10), dp(8));
        body.setBackground(HorizonsKit.plate(Workspace.COLOR_PANEL, 12, true, true));
        body.setClipToOutline(true);

        // header — micro-caps brand, task chip, settings, close
        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brandCol = new LinearLayout(activity);
        brandCol.setOrientation(LinearLayout.VERTICAL);
        brandCol.addView(microCaps("HANDLER // GM"));
        TextView title = new TextView(activity);
        title.setText("AI Handler");
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Workspace.COLOR_TEXT);
        brandCol.addView(title);
        head.addView(brandCol, new LinearLayout.LayoutParams(0, -2, 1f));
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
        modelPill = smallButton(modelShortLabel(), Workspace.COLOR_FOLDER);
        modelPill.setOnClickListener(v -> showModelSheet());
        strip.addView(modelPill, new LinearLayout.LayoutParams(-2, dp(30)));
        keyDot = text("", 11, Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(-2, -2);
        dotLp.leftMargin = dp(8);
        strip.addView(keyDot, dotLp);
        TextView spacer = new TextView(activity);
        strip.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        webFlag = microCaps(webSearchOn() ? "WEB" : "LOCAL");
        strip.addView(webFlag, new LinearLayout.LayoutParams(-2, -2));
        body.addView(strip, stripLp);

        // settings sheet — Gemini key + web search (strictly Gemini)
        settingsSheet = new LinearLayout(activity);
        settingsSheet.setOrientation(LinearLayout.VERTICAL);
        settingsSheet.addView(microCaps("GEMINI API"), rowParams());
        keyField = field("Gemini API key", true);
        settingsSheet.addView(keyField, rowParams());
        webBox = new CheckBox(activity);
        webBox.setText("Web search (grounding — non-Gemma models)");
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
        emptyState.setPadding(0, dp(34), 0, dp(34));
        TextView mark = text("◈", 40, Workspace.COLOR_FOLDER);
        mark.setGravity(Gravity.CENTER);
        emptyState.addView(mark);
        TextView welcome = text("Everyday AI, same engine.", 19, Workspace.COLOR_TEXT);
        welcome.setTypeface(Typeface.DEFAULT_BOLD);
        welcome.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-1, -2);
        wLp.topMargin = dp(12);
        emptyState.addView(welcome, wLp);
        TextView sub = text("TALK — generic agent multi-task\n"
                + "FIX — error checks with one-tap patches\n"
                + "ASSETS — organize your game files\n"
                + "Gemini key required (⚙) · models editable (model pill)",
                12, Workspace.COLOR_MUTED);
        sub.setGravity(Gravity.CENTER);
        sub.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
        sLp.topMargin = dp(8);
        emptyState.addView(sub, sLp);
        chatList.addView(emptyState);

        for (String[] m : history) bubble(m[0], m[1], false);

        status = text("", 11, Workspace.COLOR_MUTED);
        body.addView(status, rowParams());

        // composer — attach (+), task pill, send/stop (↑)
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
        rowIn.addView(iconButton("+", v -> showAttachMenu()), iconParams());
        taskPill = smallButton(taskLabel(), Workspace.COLOR_FOLDER);
        taskPill.setOnClickListener(v -> cycleTask());
        LinearLayout.LayoutParams taskLp = new LinearLayout.LayoutParams(-2, dp(34));
        taskLp.leftMargin = dp(4);
        rowIn.addView(taskPill, taskLp);
        TextView spacer2 = new TextView(activity);
        rowIn.addView(spacer2, new LinearLayout.LayoutParams(0, 1, 1f));
        sendButton = smallButton("↑", Workspace.COLOR_FIELD);
        sendButton.setTextSize(16);
        sendButton.setTextColor(Workspace.COLOR_ACCENT_TEXT);
        sendButton.setBackground(circle(Workspace.COLOR_FOLDER));
        sendButton.setOnClickListener(v -> {
            if (running) {
                stopRequested = true;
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
        HorizonsKit.assembleIn(body, 0);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.6f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            android.graphics.Rect visible = new android.graphics.Rect();
            activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
            int width = visible.width() > 0 ? visible.width()
                    : activity.getResources().getDisplayMetrics().widthPixels;
            int height = visible.height() > 0 ? visible.height()
                    : activity.getResources().getDisplayMetrics().heightPixels;
            window.setLayout(Math.min(width - dp(16), dp(580)), (int) (height * 0.92f));
        }
    }

    static void dismiss() {
        if (modelSheet != null && modelSheet.isShowing()) modelSheet.dismiss();
        if (dialog != null && dialog.isShowing()) {
            final Dialog d = dialog;
            HorizonsKit.disassemble(d.getWindow().getDecorView(), () -> {
                d.dismiss();
                dialog = null;
            });
            return;
        }
        dialog = null;
    }

    // ---------------------------------------------------------------- models
    private static List<String> modelIds() {
        List<String> out = new ArrayList<>();
        android.content.SharedPreferences p = prefs();
        String raw = p.getString("models", null);
        if (raw != null) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) out.add(arr.getString(i));
            } catch (Exception ignored) {
            }
        }
        if (out.isEmpty()) {
            for (String m : DEFAULT_MODELS) out.add(m);
        }
        return out;
    }

    private static void saveModels(List<String> models) {
        JSONArray arr = new JSONArray();
        for (String m : models) arr.put(m);
        prefs().edit().putString("models", arr.toString()).apply();
    }

    /** What each model can do — shown in the MODELS sheet. */
    private static String capabilities(String id) {
        String low = id.toLowerCase(java.util.Locale.ROOT);
        if (low.contains("gemma")) {
            return "Error detection · code fixes · open Gemma model (no web tool)";
        }
        if (low.contains("flash-lite") || low.contains("flash")) {
            return "Fast everyday calls · asset management · web search · general agent";
        }
        if (low.contains("pro")) {
            return "Deep reasoning · complex multi-file builds · web search";
        }
        return "Custom Gemini model · general agent · web search (if supported)";
    }

    /**
     * AUTO model choice: FIX/error-like questions and quick lookups go to the
     * lightest model, deep multi-file builds to the strongest one (a Gemini
     * Pro if the user added one), otherwise the default flash-lite.
     */
    private static String autoModelFor(String question) {
        List<String> models = modelIds();
        String q = question == null ? "" : question.toLowerCase(java.util.Locale.ROOT);
        boolean errorish = q.contains("error") || q.contains("not working")
                || q.contains("crash") || q.contains("fix") || q.contains("bug")
                || q.contains("nil") || q.contains("wrong");
        boolean deep = q.contains("build") || q.contains("create") || q.contains("design")
                || q.contains("implement") || q.contains("framework") || q.contains("scene")
                || q.contains("project") || q.length() > 240;
        String pro = null, flash = null, gemma = null;
        for (String m : models) {
            String low = m.toLowerCase(java.util.Locale.ROOT);
            if (low.contains("pro") && pro == null) pro = m;
            else if ((low.contains("flash") || low.contains("lite")) && flash == null) flash = m;
            else if (low.contains("gemma") && gemma == null) gemma = m;
        }
        if (deep && pro != null) return pro;
        if (deep && flash != null) return flash;
        if (errorish && gemma != null) return gemma;
        if (flash != null) return flash;
        return models.get(0);
    }

    private static boolean supportsWeb(String id) {
        return !id.toLowerCase(java.util.Locale.ROOT).startsWith("gemma");
    }

    private static String modelShortLabel() {
        return model == null ? "" : model.replace("gemini-", "gem-").replace("gemma-", "gema-");
    }

    private static void showModelSheet() {
        if (modelSheet != null && modelSheet.isShowing()) return;
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(14), dp(16), dp(12));
        body.setBackground(HorizonsKit.plate(Workspace.COLOR_PANEL, 12, true, true));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(microCaps("MODELS // CAPABILITIES"), new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(iconButton("✕", v -> modelSheet.dismiss()), iconParams());
        body.addView(head);

        modelList = new LinearLayout(activity);
        modelList.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(modelList, new ViewGroup.LayoutParams(-1, -2));
        body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        rebuildModelList();

        LinearLayout addRow = new LinearLayout(activity);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText addField = field("add any Gemini model id…", false);
        addRow.addView(addField, new LinearLayout.LayoutParams(0, -2, 1f));
        Button add = smallButton("ADD", Workspace.COLOR_IMAGE);
        add.setOnClickListener(v -> {
            String id = addField.getText().toString().trim();
            if (id.isEmpty()) return;
            List<String> models = modelIds();
            if (!models.contains(id)) {
                models.add(id);
                saveModels(models);
                rebuildModelList();
                bubble("system", "Model added: " + id + "\n· " + capabilities(id));
            }
            addField.setText("");
        });
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-2, dp(34));
        addLp.leftMargin = dp(6);
        addRow.addView(add, addLp);
        LinearLayout.LayoutParams addRowLp = new LinearLayout.LayoutParams(-1, -2);
        addRowLp.topMargin = dp(10);
        body.addView(addRow, addRowLp);

        modelSheet = new CodeLoveNotice.HostDialog(activity);
        modelSheet.setContentView(body);
        modelSheet.setCanceledOnTouchOutside(true);
        modelSheet.show();
        Window w = modelSheet.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(dp(420), (int) (
                activity.getResources().getDisplayMetrics().heightPixels * 0.72f));
        }
    }

    private static void rebuildModelList() {
        if (modelList == null) return;
        modelList.removeAllViews();
        List<String> models = modelIds();
        for (final String id : models) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(box(id.equals(model) ? Workspace.COLOR_FOLDER : Workspace.COLOR_FIELD,
                12, !id.equals(model)));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                model = id;
                prefs().edit().putString("model", id).apply();
                refreshStrip();
                modelSheet.dismiss();
                bubble("system", "Model → " + id + "\n· " + capabilities(id));
            });

            LinearLayout nameRow = new LinearLayout(activity);
            nameRow.setOrientation(LinearLayout.HORIZONTAL);
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(id, 14, id.equals(model)
                ? Workspace.COLOR_ACCENT_TEXT : Workspace.COLOR_TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            nameRow.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            if (models.size() > 1) {
                TextView del = text("✕", 13, id.equals(model)
                    ? Workspace.COLOR_ACCENT_TEXT : Workspace.COLOR_MUTED);
                del.setPadding(dp(10), dp(2), dp(2), dp(2));
                del.setOnClickListener(v -> {
                    List<String> updated = modelIds();
                    updated.remove(id);
                    saveModels(updated);
                    if (id.equals(model)) {
                        model = updated.get(0);
                        prefs().edit().putString("model", model).apply();
                    }
                    rebuildModelList();
                    refreshStrip();
                });
                nameRow.addView(del, new LinearLayout.LayoutParams(-2, -2));
            }
            row.addView(nameRow, new LinearLayout.LayoutParams(-1, -2));

            TextView caps = text(capabilities(id), 11, id.equals(model)
                ? Workspace.COLOR_ACCENT_TEXT : Workspace.COLOR_MUTED);
            LinearLayout.LayoutParams capsLp = new LinearLayout.LayoutParams(-1, -2);
            capsLp.topMargin = dp(3);
            row.addView(caps, capsLp);
            modelList.addView(row, rowParams());
        }
    }

    // ---------------------------------------------------------------- tasks
    private static String taskLabel() {
        return TASK_LABELS[task];
    }

    private static void cycleTask() {
        task = (task + 1) % TASK_LABELS.length;
        prefs().edit().putInt("task", task).apply();
        refreshStrip();
        String note;
        if (task == TASK_TALK) {
            note = "TALK — generic agent multi-task: ask anything, read files, get patches.";
        } else if (task == TASK_FIX) {
            note = "FIX — error detection: paste an error or attach a file (＋), get "
                + "diagnosis and -- FILE: patches.";
        } else if (task == TASK_ASSETS) {
            note = "ASSETS — asset management: inventory, naming, loading snippets "
                + "(flash-lite handles this best).";
        } else {
            note = "AUTO — the handler picks the right mode per message (talk / fix / assets) "
                + "and the best model from your list, automatically.";
        }
        bubble("system", note);
    }

    private static boolean webSearchOn() {
        return webBox != null && webBox.isChecked()
            && model != null && supportsWeb(model);
    }

    private static void refreshStrip() {
        modelPill.setText(modelShortLabel());
        taskPill.setText(taskLabel());
        boolean keyed = !prefs().getString("key_gemini", "").trim().isEmpty();
        keyDot.setText(keyed ? "● keyed" : "○ no key");
        keyDot.setTextColor(keyed ? Workspace.COLOR_IMAGE : Workspace.COLOR_DANGER);
        if (webFlag != null) webFlag.setText(webSearchOn() ? "WEB" : "LOCAL");
    }

    private static android.content.SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    private static void toggleSettings() {
        settingsSheet.setVisibility(settingsSheet.getVisibility() == View.VISIBLE
            ? View.GONE : View.VISIBLE);
    }

    /** Attach menu: current file, any file from the project (picker), or clear chat. */
    private static void showAttachMenu() {
        final Dialog menu = new CodeLoveNotice.HostDialog(activity);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(6), dp(8), dp(6));
        card.setBackground(HorizonsKit.plate(Workspace.COLOR_PANEL, 8, true, true));
        addMenuItem(menu, card, "Attach current file", () -> attachCurrentFile());
        addMenuItem(menu, card, "Pick a project file…", () -> {
            if (host == null) return;
            host.pickFile((relPath, body) -> {
                history.add(new String[]{"user",
                    "[Attached file " + relPath + "]\n" + body});
                bubble("user", "📎 attached " + relPath);
            });
        });
        addMenuItem(menu, card, "Clear conversation", () -> {
            history.clear();
            chatList.removeAllViews();
            chatList.addView(emptyState);
            bubble("system", "Conversation cleared.");
        });
        menu.setContentView(card);
        menu.setCanceledOnTouchOutside(true);
        menu.show();
        HorizonsKit.assembleIn(card, 0);
        Window w = menu.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.35f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
    }

    private static void addMenuItem(final Dialog menu, LinearLayout card,
            String label, Runnable action) {
        TextView item = new TextView(activity);
        item.setText(label);
        item.setTextSize(15);
        item.setTextColor(Workspace.COLOR_TEXT);
        item.setPadding(dp(16), 0, dp(16), 0);
        item.setOnClickListener(v -> {
            if (menu.isShowing()) menu.dismiss();
            action.run();
        });
        card.addView(item, new LinearLayout.LayoutParams(-1, dp(44)));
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
        sb.append("You are the Horizon-Lite handler: the everyday AI inside a Lua/LÖVE ")
          .append("game studio for Android. Same engine knowledge as the main agent, ")
          .append("optimized for quick, concrete answers.\n");
        if (task == TASK_AUTO) {
            sb.append("TASK: auto. Choose the right stance yourself from the message: ")
              .append("explain/plan (talk), error-fix, or asset management. Say which stance ")
              .append("you chose in one first line like [mode: fix].\n");
        } else if (task == TASK_FIX) {
            sb.append("TASK: error detection and fixing. Find syntax errors, nil-index ")
              .append("risks, wrong LÖVE API usage (LÖVE 11.5, LuaJIT 5.1 — no Lua 5.2+), ")
              .append("logic bugs and performance traps. Format each issue as: file — ")
              .append("location — what is wrong — how to fix. When a file needs changes, ")
              .append("output the complete corrected file in a `-- FILE: <relative/path>` ")
              .append("block so it can be applied in one tap. If you need a file you were ")
              .append("not given, request it with a line `READ: <relative/path>`.\n");
        } else if (task == TASK_ASSETS) {
            sb.append("TASK: asset management. Inventory the project's media files ")
              .append("(sprites, audio, fonts), flag missing/unused/oversized ones, ")
              .append("suggest naming and folders, give love.graphics/love.audio loading ")
              .append("snippets. Use `READ:` to inspect code that loads assets and ")
              .append("`-- FILE:` blocks when code must change.\n");
        } else {
            sb.append("TASK: generic agent. Multi-task: explain, plan, search the web, ")
              .append("write or fix game code. Use `READ: <relative/path>` to inspect ")
              .append("project files and `-- FILE:` blocks to deliver file changes.\n");
        }
        sb.append("Be short and concrete. No preamble.\n\n")
          .append("PROJECT TREE:\n").append(host != null ? host.projectTree() : "(none)")
          .append('\n');
        if (host != null) {
            List<String> assets = host.assetNames();
            if (!assets.isEmpty()) {
                sb.append("\nASSET FILES:\n");
                for (String asset : assets) sb.append("- ").append(asset).append('\n');
            }
            String current = host.currentFileContent();
            if (current != null) {
                sb.append("\nOPEN FILE ").append(host.currentFilePath()).append(":\n")
                  .append(truncate(current, 10000)).append('\n');
            }
            sb.append("\nENGINE REFERENCE (excerpt):\n")
              .append(truncate(HorizonsAi.frameworkDoc(), 7000)).append('\n');
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- send
    private static void send() {
        final String question = input.getText().toString().trim();
        if (question.isEmpty() || running) return;
        final String apiKey = keyField.getText().toString().trim();
        if (apiKey.isEmpty()) {
            bubble("system", "⚠ The handler is strictly Gemini — add your API key in ⚙.");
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
        lastQuestion = question;
        if (task == TASK_AUTO) {
            model = autoModelFor(question);
            prefs().edit().putString("model", model).apply();
            refreshStrip();
        }
        status.setText(taskLabel() + " · " + modelShortLabel() + " …");

        runRound(apiKey, webSearchOn(), 0, new StringBuilder());
    }

    /**
     * One conversational round. If the reply asks for files (READ: lines),
     * feeds them back and continues — up to READ_ROUNDS_MAX rounds.
     */
    private static void runRound(final String apiKey, final boolean web,
            final int round, final StringBuilder trace) {
        if (stopRequested) {
            finishStop();
            return;
        }
        new Thread(() -> {
            try {
                String reply = callGemini(apiKey, web);
                if (stopRequested) {
                    finishStop();
                    return;
                }
                List<String> wanted = parseReadRequests(reply);
                if (!wanted.isEmpty() && round < READ_ROUNDS_MAX && host != null) {
                    StringBuilder feed = new StringBuilder();
                    feed.append("[Handler reads requested files]\n");
                    Set<String> seen = new HashSet<>();
                    int given = 0;
                    for (String rel : wanted) {
                        if (!seen.add(rel) || given >= 3) continue;
                        given++;
                        String body = host.readProjectFile(rel);
                        feed.append("--- FILE ").append(rel).append(" ---\n")
                            .append(body == null ? "(unreadable)" : truncate(body, 9000))
                            .append('\n');
                    }
                    if (given > 0) {
                        history.add(new String[]{"assistant", reply});
                        history.add(new String[]{"user", feed.toString()});
                        trace.append("read ").append(given).append(" file(s); ");
                        final int readCount = given;
                        ui(() -> {
                            status.setText("reading requested files… (" + (round + 1)
                                + "/" + READ_ROUNDS_MAX + ")");
                            bubble("system", "📄 reading " + readCount
                                + " file(s) you asked for…");
                        });
                        runRound(apiKey, web, round + 1, trace);
                        return;
                    }
                }
                final String traceText = trace.toString();
                finishReply(reply, traceText);
            } catch (final Exception e) {
                final String raw = e.getMessage() == null ? e.toString() : e.getMessage();
                ui(() -> {
                    running = false;
                    status.setText("request failed");
                    if (raw.contains("404") || raw.contains("NOT_FOUND")) {
                        bubble("system", "⚠ Model \"" + model + "\" is not available on "
                            + "your Gemini key (HTTP 404).\nTap the model pill → ADD a "
                            + "model id that your key supports (e.g. gemini-2.0-flash), "
                            + "then send again.");
                    } else if (raw.contains("400") || raw.contains("API_KEY")) {
                        bubble("system", "⚠ Gemini rejected the key — check it in ⚙.\n"
                            + raw);
                    } else {
                        bubble("system", "⚠ " + raw + "\nCheck the key in ⚙ and that "
                            + "the device is online.");
                    }
                });
            }
        }, "horizons-handler").start();
    }

    private static void finishStop() {
        ui(() -> {
            running = false;
            status.setText("stopped");
            bubble("system", "Stopped — the reply was discarded.");
        });
    }

    private static void finishReply(String reply, String trace) {
        if (reply == null || reply.trim().isEmpty()) {
            ui(() -> {
                running = false;
                status.setText("empty reply");
            });
            return;
        }
        history.add(new String[]{"user", lastQuestion});
        history.add(new String[]{"assistant", reply});
        while (history.size() > HISTORY_MAX) history.remove(0);
        String visible = reply.replaceAll("(?m)^\\s*READ:.*$", "").trim();
        final List<String[]> files = HorizonsAi.parseFileBlocks(reply);
        ui(() -> {
            running = false;
            status.setText(trace.isEmpty() ? "done · " + modelShortLabel()
                : "done — " + trace + "· " + modelShortLabel());
            bubble("assistant", visible);
            if (!files.isEmpty()) addApplyButtons(files);
        });
    }

    /** `READ: relative/path` lines in a reply (max 5 taken). */
    private static List<String> parseReadRequests(String reply) {
        List<String> out = new ArrayList<>();
        if (reply == null) return out;
        for (String line : reply.split("\n")) {
            String t = line.trim();
            if (t.startsWith("READ:")) {
                String rel = t.substring(5).trim();
                if (!rel.isEmpty() && !rel.contains("..") && out.size() < 5) out.add(rel);
            }
        }
        return out;
    }

    /** One-shot Gemini API call over the session history. */
    private static String callGemini(String apiKey, boolean web) throws Exception {
        boolean gemma = model.toLowerCase(java.util.Locale.ROOT).startsWith("gemma");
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
            ? systemPrompt() + "\n\nUSER REQUEST:\n" + lastQuestion
            : lastQuestion));
        userTurn.put("parts", userParts);
        contents.put(userTurn);
        body.put("contents", contents);
        if (!gemma) {
            body.put("systemInstruction", new JSONObject().put("parts",
                new JSONArray().put(new JSONObject().put("text", systemPrompt()))));
            if (web) {
                body.put("tools", new JSONArray().put(
                    new JSONObject().put("google_search", new JSONObject())));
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
                + sb.substring(0, Math.min(240, sb.length())));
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
                boolean ok = host != null && host.writeProjectFile(entry[0], entry[1]);
                apply.setEnabled(!ok);
                apply.setText(ok ? "✓ " + entry[0] : "⚠ retry " + entry[0]);
                if (!ok) bubble("system", "⚠ write failed for " + entry[0]
                        + " — path invalid or SAF denied.");
            });
            LinearLayout wrap = new LinearLayout(activity);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding(dp(6), dp(2), dp(6), dp(2));
            wrap.addView(apply, new LinearLayout.LayoutParams(-1, dp(34)));
            chatList.addView(wrap);
        }
        chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    // ---------------------------------------------------------------- ui
    private static void ui(Runnable r) {
        activity.runOnUiThread(r);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "\n…(truncated)";
    }

    private static void bubble(String role, String content, boolean animate) {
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
        if (animate) {
            wrap.setAlpha(0f);
            wrap.setTranslationY(dp(10));
            wrap.animate().alpha(1f).translationY(0f).setDuration(190)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                .start();
        }
        chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private static void bubble(String role, String content) {
        bubble(role, content, true);
    }

    private static TextView text(String s, int size, int color) {
        TextView v = new TextView(activity);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private static TextView microCaps(String s) {
        TextView v = new TextView(activity);
        v.setText(s);
        v.setTextSize(8);
        v.setLetterSpacing(0.2f);
        v.setTypeface(Typeface.MONOSPACE);
        v.setTextColor(Workspace.COLOR_FOLDER);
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
            d.setStroke(Math.max(1, dp(1)), Workspace.COLOR_BORDER);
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
