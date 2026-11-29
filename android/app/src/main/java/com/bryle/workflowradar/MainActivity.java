package com.bryle.workflowradar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.UnknownHostException;
import java.net.URL;
import java.net.URLEncoder;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;

public class MainActivity extends Activity {
    private static final int BG = Color.rgb(14, 22, 22);
    private static final int PANEL = Color.rgb(24, 35, 34);
    private static final int PANEL_ALT = Color.rgb(18, 28, 28);
    private static final int LINE = Color.rgb(48, 65, 62);
    private static final int TEXT = Color.rgb(231, 239, 235);
    private static final int MUTED = Color.rgb(163, 181, 174);
    private static final int MINT = Color.rgb(166, 220, 201);
    private static final int GREEN = Color.rgb(164, 211, 181);
    private static final int RED = Color.rgb(225, 164, 164);
    private static final int BLUE = Color.rgb(166, 197, 214);
    private static final int AMBER = Color.rgb(220, 198, 151);
    private static final String KEY_ALIAS = "workflow_radar_pat_key";
    private static final String PREFS = "workflow_radar_secure";
    private static final String RUN_CACHE_PREFS = "workflow_radar_cache";
    private static final int SAVE_ARTIFACT_REQUEST = 7401;
    private File pendingArtifactFile;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<JSONObject> runs = new ArrayList<>();
    private String tokenInMemory = "";
    private String currentFilter = "all";
    private String selectedRepo = "";
    private EditText tokenField;
    private EditText repositoriesField;
    private TextView messageView;
    private TextView totalValue;
    private TextView activeValue;
    private TextView failedValue;
    private TextView passedValue;
    private TextView updatedView;
    private LinearLayout runList;
    private Button findButton;
    private Button loadButton;
    private Button refreshButton;
    private ProgressBar progressBar;
    private HorizontalScrollView repoSwitchScroll;
    private LinearLayout repoSwitchRow;
    private final Handler progressHandler = new Handler(Looper.getMainLooper());
    private long progressStartedAt;
    private int progressDone;
    private int progressTotal;
    private String progressLabel = "Loading";
    private final Runnable progressTicker = new Runnable() {
        @Override public void run() {
            if (progressBar == null || progressBar.getVisibility() != View.VISIBLE) return;
            updateProgressText();
            progressHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        setContentView(buildScreen());
        try { tokenInMemory = readSavedToken(); } catch (Exception ignored) { tokenInMemory = ""; }
        if (!tokenInMemory.isEmpty()) setMessage("Encrypted token loaded. Add repos or discover them.", GREEN);
        repositoriesField.setText(getSharedPreferences(RUN_CACHE_PREFS, MODE_PRIVATE).getString("selected_repos", ""));
        restoreRunCache();
        refreshRepoSwitch();
        if (runs.isEmpty()) showEmptyState("Connect GitHub or add repositories below to see recent runs.");
        else {
            updatedView.setText("Saved results  |  refresh to check GitHub");
            renderRuns();
        }
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        tokenInMemory = "";
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SAVE_ARTIFACT_REQUEST && resultCode == RESULT_OK && data != null && data.getData() != null && pendingArtifactFile != null) {
            File file = pendingArtifactFile;
            worker.execute(() -> {
                try (InputStream in = new java.io.FileInputStream(file); OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                    if (out == null) throw new Exception("Could not open the selected save location.");
                    byte[] buffer = new byte[8192]; int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                    out.flush(); file.delete();
                    runOnUiThread(() -> setMessage("Artifact saved successfully.", GREEN));
                } catch (Exception e) { runOnUiThread(() -> setMessage("Could not save artifact: " + shortError(e), RED)); }
                finally { pendingArtifactFile = null; }
            });
        }
    }

    private View buildScreen() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(22), dp(12), dp(22), dp(10));
        ImageView radarIcon = new ImageView(this);
        radarIcon.setImageResource(R.drawable.ic_radar);
        radarIcon.setColorFilter(MINT);
        radarIcon.setPadding(dp(7), dp(7), dp(7), dp(7));
        radarIcon.setBackground(shape(PANEL, LINE, 13));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(38), dp(38));
        iconParams.rightMargin = dp(10);
        header.addView(radarIcon, iconParams);
        TextView brand = text("WORKFLOW RADAR", 12, MINT, true);
        brand.setLetterSpacing(0.12f);
        header.addView(brand, new LinearLayout.LayoutParams(0, dp(38), 1));
        TextView badge = text("CONNECT", 10, MINT, true);
        badge.setPadding(dp(11), dp(8), dp(11), dp(8));
        badge.setBackground(shape(PANEL, LINE, 24));
        header.addView(badge);
        page.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(34));
        scroll.addView(content);

        LinearLayout connectCard = card();
        content.addView(connectCard, margin(0, 0, 0, 14));
        addSectionTitle(connectCard, "Connect GitHub", "Use a fine-grained token with read-only access.");
        addLabel(connectCard, "PERSONAL ACCESS TOKEN");
        LinearLayout tokenRow = new LinearLayout(this);
        tokenRow.setGravity(Gravity.CENTER_VERTICAL);
        tokenField = input("github_pat_...", false);
        tokenRow.addView(tokenField, new LinearLayout.LayoutParams(0, dp(52), 1));
        connectCard.addView(tokenRow);
        TextView tokenHint = text("Actions: Read-only + Metadata: Read-only. Saved encrypted on this device and hidden after entry.", 11, MUTED, false);
        connectCard.addView(tokenHint, margin(0, 7, 0, 12));

        findButton = button("Find repos and load runs", true);
        findButton.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_radar, 0, 0, 0);
        findButton.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(BG));
        findButton.setCompoundDrawablePadding(dp(7));
        connectCard.addView(findButton, fullButtonParams());
        findButton.setOnClickListener(v -> discoverAndLoad());
        Button clear = button("Clear token", false);
        LinearLayout.LayoutParams clearParams = fullButtonParams();
        clearParams.topMargin = dp(8);
        connectCard.addView(clear, clearParams);
        clear.setOnClickListener(v -> {
            tokenInMemory = "";
            tokenField.setText("");
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().clear().apply();
            setMessage("Saved token removed from this device.", MUTED);
        });

        addLabel(connectCard, "OR ENTER REPOSITORIES MANUALLY");
        repositoriesField = input("owner/repository", true);
        repositoriesField.setMinLines(2);
        repositoriesField.setMaxLines(5);
        repositoriesField.setGravity(Gravity.TOP | Gravity.START);
        repositoriesField.setHint("owner/repository");
        repositoriesField.setTextColor(TEXT);
        connectCard.addView(repositoriesField, margin(0, 0, 0, 9));
        loadButton = button("Load workflow runs", false);
        loadButton.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_refresh, 0, 0, 0);
        loadButton.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(MINT));
        loadButton.setCompoundDrawablePadding(dp(7));
        connectCard.addView(loadButton, fullButtonParams());
        loadButton.setOnClickListener(v -> loadRunsFromField());

        LinearLayout activityCard = card();
        content.addView(activityCard, margin(0, 0, 0, 14));
        content.removeView(activityCard);
        content.addView(activityCard, 0);
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleStack = new LinearLayout(this);
        titleStack.setOrientation(LinearLayout.VERTICAL);
        titleStack.addView(text("Recent activity", 19, TEXT, true));
        updatedView = text("Waiting for repositories", 11, MUTED, false);
        titleStack.addView(updatedView, margin(0, 4, 0, 0));
        titleRow.addView(titleStack, new LinearLayout.LayoutParams(0, -2, 1));
        refreshButton = button("Refresh", false);
        refreshButton.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_refresh, 0, 0, 0);
        refreshButton.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(MINT));
        refreshButton.setCompoundDrawablePadding(dp(5));
        titleRow.addView(refreshButton, new LinearLayout.LayoutParams(dp(104), dp(40)));
        refreshButton.setOnClickListener(v -> refreshCurrentView());
        activityCard.addView(titleRow);

        TextView repoLabel = text("REPOSITORY", 10, MUTED, true);
        repoLabel.setLetterSpacing(0.08f);
        activityCard.addView(repoLabel, margin(0, 14, 0, 6));
        repoSwitchScroll = new HorizontalScrollView(this);
        repoSwitchScroll.setHorizontalScrollBarEnabled(false);
        repoSwitchRow = new LinearLayout(this);
        repoSwitchRow.setOrientation(LinearLayout.HORIZONTAL);
        repoSwitchScroll.addView(repoSwitchRow);
        activityCard.addView(repoSwitchScroll, margin(0, 0, 0, 4));

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(16), 0, dp(12));
        totalValue = addStat(stats, "RUNS", 0);
        activeValue = addStat(stats, "ACTIVE", 1);
        failedValue = addStat(stats, "FAILED", 2);
        passedValue = addStat(stats, "PASSED", 3);
        activityCard.addView(stats);

        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        String[][] options = {{"All", "all"}, {"Active", "active"}, {"Failed", "failure"}, {"Passed", "success"}};
        for (String[] option : options) {
            TextView chip = text(option[0], 12, MUTED, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(14), dp(9), dp(14), dp(9));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, dp(36));
            cp.rightMargin = dp(7);
            filters.addView(chip, cp);
            chip.setOnClickListener(v -> {
                currentFilter = option[1];
                for (int i = 0; i < filters.getChildCount(); i++) {
                    TextView item = (TextView) filters.getChildAt(i);
                    boolean selected = item.getText().toString().equals(option[0]);
                    item.setTextColor(selected ? BG : MUTED);
                    item.setBackground(shape(selected ? MINT : PANEL_ALT, selected ? MINT : LINE, 24));
                }
                renderRuns();
            });
        }
        filterScroll.addView(filters);
        activityCard.addView(filterScroll, margin(0, 0, 0, 10));
        TextView firstChip = (TextView) filters.getChildAt(0);
        firstChip.setTextColor(BG);
        firstChip.setBackground(shape(MINT, MINT, 24));

        messageView = text("Ready", 11, MUTED, false);
        messageView.setMinHeight(dp(22));
        activityCard.addView(messageView, margin(0, 0, 0, 8));
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.setVisibility(View.GONE);
        progressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        progressBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(LINE));
        activityCard.addView(progressBar, margin(0, 0, 0, 10));
        runList = new LinearLayout(this);
        runList.setOrientation(LinearLayout.VERTICAL);
        activityCard.addView(runList);

        TextView privacy = text("Your token is sent to GitHub over HTTPS. Its saved copy is encrypted with Android Keystore and stays on this device.", 11, MUTED, false);
        privacy.setPadding(dp(2), dp(4), dp(2), dp(8));
        content.addView(privacy);
        TextView footer = text("LATEST 10 RUNS PER SELECTED REPOSITORY", 9, MUTED, true);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(8), 0, dp(10));
        content.addView(footer);
        badge.setOnClickListener(v -> scroll.post(() -> scroll.smoothScrollTo(0, connectCard.getTop())));
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return page;
    }

    private void discoverAndLoad() {
        String candidate = tokenField.getText().toString().trim();
        if (candidate.isEmpty()) {
            setMessage("Enter a PAT to discover repositories. You can also enter public repos manually.", AMBER);
            return;
        }
        try { saveToken(candidate); tokenInMemory = candidate; tokenField.setText(""); }
        catch (Exception e) { setMessage("Could not securely save token: " + shortError(e), RED); return; }
        setBusy(true, "Finding repositories you can access...");
        startProgress(10, "Discovering repositories");
        worker.execute(() -> {
            try {
                List<String> found = fetchRepositories();
                runOnUiThread(() -> {
                    repositoriesField.setText(join(found));
                    refreshRepoSwitch();
                    if (found.isEmpty()) {
                        setBusy(false, "No repositories found for this token.", AMBER);
                        return;
                    }
                    setBusy(false, "Choose which repositories to monitor.", GREEN);
                    showRepositoryPicker(found);
                });
            } catch (Exception e) {
                runOnUiThread(() -> setBusy(false, friendlyError(e), RED));
            }
        });
    }

    private void loadRunsFromField() {
        String entered = tokenField.getText().toString().trim();
        if (!entered.isEmpty()) {
            try { saveToken(entered); tokenInMemory = entered; tokenField.setText(""); }
            catch (Exception e) { setMessage("Could not securely save token: " + shortError(e), RED); return; }
        }
        if (tokenInMemory.isEmpty()) {
            try { tokenInMemory = readSavedToken(); } catch (Exception ignored) { tokenInMemory = ""; }
        }
        List<String> names = parseNames(repositoriesField.getText().toString());
        if (names.isEmpty()) {
            setMessage("Enter at least one repository as owner/name.", AMBER);
            return;
        }
        hideKeyboard();
        showRepositoryPicker(names);
    }

    private void showRepositoryPicker(List<String> names) {
        if (names.isEmpty()) { setMessage("No repositories to select.", AMBER); return; }
        boolean[] checked = new boolean[names.size()];
        java.util.Arrays.fill(checked, true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(5), dp(20), dp(4));
        TextView subtitle = text("Choose the repositories to include. Only their latest 10 runs are checked.", 13, MUTED, false);
        box.addView(subtitle, margin(0, 0, 0, 8));
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.END);
        TextView all = text("Select all", 12, MINT, true);
        TextView none = text("Clear", 12, MINT, true);
        all.setPadding(dp(10), dp(9), dp(10), dp(9));
        none.setPadding(dp(10), dp(9), dp(10), dp(9));
        actions.addView(all); actions.addView(none);
        box.addView(actions);
        ScrollView listScroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < names.size(); i++) {
            final int index = i;
            android.widget.CheckBox item = new android.widget.CheckBox(this);
            item.setText(names.get(i)); item.setTextColor(TEXT); item.setTextSize(13);
            item.setButtonTintList(android.content.res.ColorStateList.valueOf(MINT));
            item.setChecked(true); item.setPadding(dp(4), dp(3), dp(4), dp(3));
            item.setOnCheckedChangeListener((button, value) -> checked[index] = value);
            list.addView(item);
            if (i < names.size() - 1) {
                View divider = new View(this); divider.setBackgroundColor(LINE);
                list.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
            }
        }
        listScroll.addView(list);
        box.addView(listScroll, new LinearLayout.LayoutParams(-1, dp(Math.min(names.size(), 8) * 47)));
        all.setOnClickListener(v -> { java.util.Arrays.fill(checked, true); for (int i=0;i<list.getChildCount();i++) if (list.getChildAt(i) instanceof android.widget.CheckBox) ((android.widget.CheckBox)list.getChildAt(i)).setChecked(true); });
        none.setOnClickListener(v -> { java.util.Arrays.fill(checked, false); for (int i=0;i<list.getChildCount();i++) if (list.getChildAt(i) instanceof android.widget.CheckBox) ((android.widget.CheckBox)list.getChildAt(i)).setChecked(false); });
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Select repositories  |  " + names.size())
                .setView(box).setNegativeButton("Cancel", (d, w) -> {}).setPositiveButton("Load selected", null).create();
        dialog.setOnShowListener(v -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            List<String> selected = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) if (checked[i]) selected.add(names.get(i));
            if (selected.isEmpty()) { setMessage("Select at least one repository to load.", AMBER); return; }
            repositoriesField.setText(join(selected));
            getSharedPreferences(RUN_CACHE_PREFS, MODE_PRIVATE).edit().putString("selected_repos", join(selected)).apply();
            if (!selected.contains(selectedRepo)) selectedRepo = "";
            refreshRepoSwitch();
            dialog.dismiss(); startRunLoad(selected);
        }));
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(shape(PANEL, LINE, 20));
    }

    private void startRunLoad(List<String> names) {
        setBusy(true, "Loading recent workflow runs...");
        startProgress(names.size(), "Preparing repository list");
        worker.execute(() -> {
            List<JSONObject> collected = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            Set<String> successfulRepos = new HashSet<>();
            int succeeded = 0;
            final int total = names.size();
            for (int index = 0; index < total; index++) {
                String name = names.get(index);
                final int completed = index + 1;
                updateProgress(completed, total, "Checking " + name);
                if (!name.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
                    errors.add(name + ": invalid owner/repository");
                    continue;
                }
                try {
                    String[] parts = name.split("/", 2);
                    JSONObject response = request("/repos/" + enc(parts[0]) + "/" + enc(parts[1]) + "/actions/runs?per_page=10");
                    JSONArray items = response.optJSONArray("workflow_runs");
                    succeeded++;
                    successfulRepos.add(name);
                    if (items == null) continue;
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject run = items.optJSONObject(i);
                        if (run != null) {
                            run.put("radarRepo", name);
                            collected.add(run);
                        }
                    }
                } catch (Exception e) {
                    errors.add(name + ": " + shortError(e));
                    if (e instanceof UnknownHostException || (e.getCause() instanceof UnknownHostException)) break;
                }
            }
            Collections.sort(collected, (a, b) -> {
                int repoOrder = a.optString("radarRepo").compareToIgnoreCase(b.optString("radarRepo"));
                return repoOrder != 0 ? repoOrder : b.optString("created_at").compareTo(a.optString("created_at"));
            });
            final List<JSONObject> latestRuns = collected;
            final Set<String> refreshedRepos = successfulRepos;
            final int loadedRepos = succeeded;
            runOnUiThread(() -> {
                if (loadedRepos > 0) {
                    List<JSONObject> merged = new ArrayList<>();
                    for (JSONObject cached : runs) {
                        if (!refreshedRepos.contains(cached.optString("radarRepo", ""))) merged.add(cached);
                    }
                    merged.addAll(latestRuns);
                    runs.clear(); runs.addAll(merged); saveRunCache();
                    refreshRepoSwitch();
                    updatedView.setText("Updated " + DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()).withZone(ZoneId.systemDefault()).format(Instant.now()) + "  |  " + loadedRepos + " repos");
                } else if (!runs.isEmpty()) {
                    updatedView.setText("Offline  |  showing saved results");
                }
                String result = errors.isEmpty() ? "Loaded " + runs.size() + " runs - up to 10 for each of " + loadedRepos + " repos." : (loadedRepos == 0 ? "GitHub unavailable. " + (runs.isEmpty() ? "Check internet and retry." : "Showing last successful results.") : "Loaded " + loadedRepos + "/" + names.size() + " repos. " + errors.get(0));
                long elapsed = Math.max(0, (System.currentTimeMillis() - progressStartedAt) / 1000);
                result += " Finished in " + (elapsed / 60) + "m " + String.format(Locale.getDefault(), "%02d", elapsed % 60) + "s.";
                setBusy(false, result, errors.isEmpty() ? GREEN : AMBER);
                renderRuns();
            });
        });
    }

    private List<String> fetchRepositories() throws Exception {
        List<String> found = new ArrayList<>();
        for (int page = 1; page <= 10; page++) {
            final int currentPage = page;
            updateProgress(currentPage, 10, "Discovering repository page " + currentPage);
            JSONArray items = requestArray("/user/repos?visibility=all&affiliation=owner,collaborator,organization_member&sort=updated&per_page=100&page=" + page);
            for (int i = 0; i < items.length(); i++) {
                JSONObject repo = items.optJSONObject(i);
                if (repo != null && !repo.optBoolean("archived", false)) found.add(repo.optString("full_name"));
            }
            if (items.length() < 100) break;
        }
        updateProgress(10, 10, "Repository discovery complete");
        return found;
    }

    private JSONObject requestObject(String path) throws Exception {
        String body = requestBody(path);
        return new JSONObject(body);
    }

    private JSONArray requestArray(String path) throws Exception {
        return new JSONArray(requestBody(path));
    }

    private JSONObject request(String path) throws Exception { return requestObject(path); }

    private String requestBody(String path) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL("https://api.github.com" + path).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        connection.setRequestProperty("User-Agent", "Workflow-Radar-Android");
        if (!tokenInMemory.isEmpty()) connection.setRequestProperty("Authorization", "Bearer " + tokenInMemory);
        int code = connection.getResponseCode();
        InputStream stream = code >= 200 && code < 400 ? connection.getInputStream() : connection.getErrorStream();
        String body = readAll(stream);
        connection.disconnect();
        if (code < 200 || code >= 300) {
            String detail = body;
            try { detail = new JSONObject(body).optString("message", body); } catch (Exception ignored) { }
            throw new Exception("GitHub " + code + ": " + detail);
        }
        return body;
    }

    private String readAll(InputStream input) throws Exception {
        if (input == null) return "";
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private void renderRuns() {
        if (runList == null) return;
        int active = 0, failed = 0, passed = 0;
        int repoRunCount = 0;
        List<JSONObject> visible = new ArrayList<>();
        for (JSONObject run : runs) {
            if (!selectedRepo.isEmpty() && !selectedRepo.equals(run.optString("radarRepo", ""))) continue;
            repoRunCount++;
            String state = status(run);
            if (state.equals("running") || state.equals("queued")) active++;
            if (state.equals("failure")) failed++;
            if (state.equals("success")) passed++;
            boolean include = currentFilter.equals("all")
                    || currentFilter.equals("active") && (state.equals("running") || state.equals("queued"))
                    || currentFilter.equals("failure") && state.equals("failure")
                    || currentFilter.equals("success") && state.equals("success");
            if (include) visible.add(run);
        }
        totalValue.setText(String.valueOf(repoRunCount));
        activeValue.setText(String.valueOf(active));
        failedValue.setText(String.valueOf(failed));
        passedValue.setText(String.valueOf(passed));
        runList.removeAllViews();
        if (visible.isEmpty()) {
            String message = repoRunCount == 0 ? (runs.isEmpty() ? "No runs yet. Connect GitHub to get started." : "No recent runs for this repository.") : "No runs match this filter.";
            TextView empty = text(message, 13, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(18), dp(24), dp(18), dp(24));
            empty.setBackground(shape(PANEL_ALT, LINE, 16));
            runList.addView(empty);
            return;
        }
        String lastRepo = "";
        for (int i = 0; i < visible.size(); i++) {
            JSONObject run = visible.get(i);
            String repo = run.optString("radarRepo", "Repository");
            if (selectedRepo.isEmpty() && !repo.equals(lastRepo)) {
                int repoCount = 0;
                for (JSONObject candidate : visible) if (repo.equals(candidate.optString("radarRepo", ""))) repoCount++;
                TextView repoHeader = text(repo + "  |  " + repoCount + " recent runs", 12, MINT, true);
                repoHeader.setPadding(dp(3), dp(12), dp(3), dp(7));
                runList.addView(repoHeader);
                lastRepo = repo;
            }
            runList.addView(runCard(run), margin(0, 0, 0, 8));
        }
    }

    private void refreshRepoSwitch() {
        if (repoSwitchRow == null) return;
        List<String> repos = parseNames(repositoriesField.getText().toString());
        if (repos.isEmpty()) {
            Set<String> seen = new HashSet<>();
            for (JSONObject run : runs) {
                String name = run.optString("radarRepo", "");
                if (!name.isEmpty() && seen.add(name)) repos.add(name);
            }
        }
        if (!selectedRepo.isEmpty() && !repos.contains(selectedRepo)) selectedRepo = "";
        repoSwitchRow.removeAllViews();
        List<String> tabs = new ArrayList<>();
        tabs.add("");
        tabs.addAll(repos);
        for (String repo : tabs) {
            int count = 0;
            for (JSONObject run : runs) if (repo.isEmpty() || repo.equals(run.optString("radarRepo", ""))) count++;
            String base = repo.isEmpty() ? "All repos" : repo.substring(repo.lastIndexOf('/') + 1);
            TextView chip = text(base + "  " + count, 12, repo.equals(selectedRepo) ? BG : MUTED, true);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setMaxWidth(dp(190));
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setContentDescription(repo.isEmpty() ? "Show runs from all repositories" : "Show runs from " + repo);
            chip.setPadding(dp(14), dp(9), dp(14), dp(9));
            chip.setBackground(shape(repo.equals(selectedRepo) ? MINT : PANEL_ALT, repo.equals(selectedRepo) ? MINT : LINE, 22));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(38));
            params.rightMargin = dp(7);
            repoSwitchRow.addView(chip, params);
            chip.setOnClickListener(v -> {
                selectedRepo = repo;
                refreshRepoSwitch();
                renderRuns();
            });
        }
    }

    private void refreshCurrentView() {
        List<String> names = new ArrayList<>();
        if (!selectedRepo.isEmpty()) names.add(selectedRepo);
        else names.addAll(parseNames(repositoriesField.getText().toString()));
        if (names.isEmpty()) { setMessage("Choose repositories in Connect first.", AMBER); return; }
        startRunLoad(names);
    }

    private View runCard(JSONObject run) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(11), dp(13), dp(11));
        card.setBackground(shape(PANEL_ALT, LINE, 15));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(run.optString("name", run.optString("display_title", "Workflow run")), 14, TEXT, true);
        title.setMaxLines(2);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        String state = status(run);
        TextView badge = text(labelFor(state), 10, colorFor(state), true);
        badge.setPadding(dp(9), dp(6), dp(9), dp(6));
        badge.setBackground(shape(withAlpha(colorFor(state), 35), withAlpha(colorFor(state), 90), 18));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.leftMargin = dp(8);
        top.addView(badge, bp);
        card.addView(top);
        if (selectedRepo.isEmpty()) {
            TextView repo = text(run.optString("radarRepo", ""), 11, MINT, true);
            card.addView(repo, margin(0, 6, 0, 1));
        }
        String branch = run.optString("head_branch", "branch?");
        String event = run.optString("event", "");
        String detail = "#" + run.optString("run_number", "-") + "  |  " + branch + (event.isEmpty() ? "" : "  |  " + event);
        card.addView(text(detail, 10, MUTED, false), margin(0, 2, 0, 0));
        String timing = duration(run) + "  |  " + formatDate(run.optString("created_at", ""));
        card.addView(text(timing, 10, MUTED, false), margin(0, 5, 0, 0));
        Button artifacts = button("Artifacts", false);
        artifacts.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_download, 0, 0, 0);
        artifacts.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(MINT));
        artifacts.setCompoundDrawablePadding(dp(5));
        LinearLayout.LayoutParams artifactParams = new LinearLayout.LayoutParams(-2, dp(38));
        artifactParams.topMargin = dp(10);
        card.addView(artifacts, artifactParams);
        artifacts.setOnClickListener(v -> loadArtifacts(run, artifacts));
        card.setOnClickListener(v -> {
            String url = run.optString("html_url", "");
            if (!url.isEmpty()) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        });
        return card;
    }

    private void loadArtifacts(JSONObject run, Button button) {
        if (tokenInMemory.isEmpty()) {
            try { tokenInMemory = readSavedToken(); } catch (Exception ignored) { tokenInMemory = ""; }
        }
        button.setEnabled(false); button.setText("Checking.");
        String repo = run.optString("radarRepo", "");
        String id = run.optString("id", "");
        worker.execute(() -> {
            try {
                String[] parts = repo.split("/", 2);
                if (parts.length != 2 || id.isEmpty()) throw new Exception("Run details are incomplete.");
                JSONObject response = request("/repos/" + enc(parts[0]) + "/" + enc(parts[1]) + "/actions/runs/" + enc(id) + "/artifacts?per_page=100");
                JSONArray items = response.optJSONArray("artifacts");
                List<JSONObject> available = new ArrayList<>();
                if (items != null) for (int i=0;i<items.length();i++) {
                    JSONObject artifact = items.optJSONObject(i);
                    if (artifact != null && !artifact.optBoolean("expired", false)) available.add(artifact);
                }
                runOnUiThread(() -> {
                    button.setEnabled(true); button.setText("Artifacts");
                    if (available.isEmpty()) { setMessage("This run has no available artifacts.", MUTED); return; }
                    String[] labels = new String[available.size()];
                    for (int i=0;i<available.size();i++) {
                        JSONObject item = available.get(i);
                        long bytes = item.optLong("size_in_bytes", 0);
                        labels[i] = item.optString("name", "Artifact") + "   |   " + (bytes < 1024*1024 ? Math.max(1, bytes/1024) + " KB" : String.format(Locale.getDefault(), "%.1f MB", bytes/1024.0/1024.0));
                    }
                    new AlertDialog.Builder(this).setTitle("Run artifacts  |  " + available.size())
                            .setItems(labels, (dialog, which) -> downloadArtifact(repo, id, available.get(which)))
                            .setNegativeButton("Close", null).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> { button.setEnabled(true); button.setText("Artifacts"); setMessage("Artifact check failed: " + shortError(e), RED); });
            }
        });
    }

    private void downloadArtifact(String repo, String runId, JSONObject artifact) {
        String[] parts = repo.split("/", 2);
        if (parts.length != 2) return;
        setMessage("Preparing " + artifact.optString("name", "artifact") + ".", BLUE);
        worker.execute(() -> {
            try {
                String path = "/repos/" + enc(parts[0]) + "/" + enc(parts[1]) + "/actions/runs/" + enc(runId) + "/artifacts/" + enc(artifact.optString("id")) + "/zip";
                HttpURLConnection connection = (HttpURLConnection) new URL("https://api.github.com" + path).openConnection();
                connection.setInstanceFollowRedirects(false); connection.setConnectTimeout(15000); connection.setReadTimeout(30000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
                connection.setRequestProperty("User-Agent", "Workflow-Radar-Android");
                connection.setRequestProperty("Authorization", "Bearer " + tokenInMemory);
                int code = connection.getResponseCode();
                String downloadUrl = connection.getHeaderField("Location");
                connection.disconnect();
                File output = new File(getCacheDir(), "artifact-" + artifact.optString("id") + ".zip");
                if ((code == 301 || code == 302 || code == 303) && downloadUrl != null) {
                    HttpURLConnection download = (HttpURLConnection) new URL(downloadUrl).openConnection();
                    download.setConnectTimeout(20000); download.setReadTimeout(60000);
                    try (InputStream in = download.getInputStream(); FileOutputStream out = new FileOutputStream(output)) {
                        byte[] buffer = new byte[16384]; int count;
                        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                    } finally { download.disconnect(); }
                } else throw new Exception("GitHub could not provide the artifact download (HTTP " + code + ").");
                runOnUiThread(() -> {
                    pendingArtifactFile = output;
                    String name = artifact.optString("name", "workflow-artifact").replaceAll("[^A-Za-z0-9._-]", "_");
                    Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    save.addCategory(Intent.CATEGORY_OPENABLE); save.setType("application/zip");
                    save.putExtra(Intent.EXTRA_TITLE, name + ".zip");
                    startActivityForResult(save, SAVE_ARTIFACT_REQUEST);
                });
            } catch (Exception e) { runOnUiThread(() -> setMessage("Download failed: " + shortError(e), RED)); }
        });
    }

    private String status(JSONObject run) {
        String status = run.optString("status", "");
        if (status.equals("in_progress")) return "running";
        if (status.equals("queued") || status.equals("waiting") || status.equals("requested") || status.equals("pending")) return "queued";
        String conclusion = run.optString("conclusion", status);
        if (conclusion.equals("success")) return "success";
        if (conclusion.equals("failure") || conclusion.equals("timed_out") || conclusion.equals("action_required")) return "failure";
        return "neutral";
    }

    private String labelFor(String state) {
        if (state.equals("running")) return "RUNNING";
        if (state.equals("queued")) return "QUEUED";
        if (state.equals("failure")) return "FAILED";
        if (state.equals("success")) return "PASSED";
        return "DONE";
    }

    private int colorFor(String state) {
        if (state.equals("running")) return BLUE;
        if (state.equals("queued")) return AMBER;
        if (state.equals("failure")) return RED;
        if (state.equals("success")) return GREEN;
        return MUTED;
    }

    private String duration(JSONObject run) {
        try {
            Instant start = Instant.parse(run.optString("run_started_at", run.optString("created_at")));
            String endText = run.optString("updated_at", "");
            Instant end = endText.isEmpty() ? Instant.now() : Instant.parse(endText);
            long minutes = Math.max(0, Duration.between(start, end).toMinutes());
            return minutes < 60 ? minutes + " min" : (minutes / 60) + "h " + (minutes % 60) + "m";
        } catch (Exception ignored) { return "Duration n/a"; }
    }

    private String formatDate(String value) {
        try { return DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault()).withZone(ZoneId.systemDefault()).format(Instant.parse(value)); }
        catch (Exception ignored) { return "Date n/a"; }
    }

    private void showEmptyState(String text) {
        if (runList == null) return;
        runList.removeAllViews();
        TextView empty = text(text, 13, MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(18), dp(24), dp(18), dp(24));
        empty.setBackground(shape(PANEL_ALT, LINE, 16));
        runList.addView(empty);
    }

    private List<String> parseNames(String input) {
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String line : input.split("\\R")) {
            String name = line.trim();
            if (!name.isEmpty() && seen.add(name)) result.add(name);
        }
        return result;
    }

    private String join(List<String> items) {
        StringBuilder out = new StringBuilder();
        for (String item : items) {
            if (out.length() > 0) out.append('\n');
            out.append(item);
        }
        return out.toString();
    }

    private String enc(String value) throws Exception { return URLEncoder.encode(value, "UTF-8"); }

    private String friendlyError(Exception e) {
        String message = shortError(e);
        if (message.contains("401")) return "GitHub rejected this token. Check it and try again.";
        if (message.contains("403")) return "Access denied or API rate limit reached. Check token permissions.";
        return message;
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY_ALIAS)) return ((SecretKey) store.getKey(KEY_ALIAS, null));
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }

    private void saveToken(String token) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] encrypted = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .putString("token", Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply();
    }

    private String readSavedToken() throws Exception {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String iv = prefs.getString("iv", null), encrypted = prefs.getString("token", null);
        if (iv == null || encrypted == null) return "";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }

    private String shortError(Exception e) {
        String message = e.getMessage() == null ? "Request failed" : e.getMessage();
        return message.length() > 160 ? message.substring(0, 160) + "..." : message;
    }

    private void saveRunCache() {
        JSONArray array = new JSONArray();
        for (JSONObject run : runs) array.put(run);
        getSharedPreferences(RUN_CACHE_PREFS, MODE_PRIVATE).edit().putString("runs", array.toString())
                .putString("updated", updatedView.getText().toString()).apply();
    }

    private void restoreRunCache() {
        try {
            android.content.SharedPreferences prefs = getSharedPreferences(RUN_CACHE_PREFS, MODE_PRIVATE);
            JSONArray array = new JSONArray(prefs.getString("runs", "[]"));
            for (int i = 0; i < array.length(); i++) { JSONObject run = array.optJSONObject(i); if (run != null) runs.add(run); }
            String updated = prefs.getString("updated", "");
            if (!updated.isEmpty() && updatedView != null) updatedView.setText("Saved  |  " + updated);
        } catch (Exception ignored) { runs.clear(); }
    }

    private void setBusy(boolean busy, String message) { setBusy(busy, message, MUTED); }

    private void startProgress(int total, String label) {
        progressTotal = Math.max(1, total);
        progressDone = 0;
        progressLabel = label;
        progressStartedAt = System.currentTimeMillis();
        progressBar.setProgress(0);
        progressBar.setVisibility(View.VISIBLE);
        progressHandler.removeCallbacks(progressTicker);
        progressHandler.post(progressTicker);
    }

    private void updateProgress(int done, int total, String label) {
        runOnUiThread(() -> {
            if (progressBar == null || progressBar.getVisibility() != View.VISIBLE) return;
            progressTotal = Math.max(1, total);
            progressDone = Math.min(done, progressTotal);
            progressLabel = label;
            progressBar.setProgress(progressDone * 100 / progressTotal);
            updateProgressText();
        });
    }

    private void updateProgressText() {
        long seconds = Math.max(0, (System.currentTimeMillis() - progressStartedAt) / 1000);
        setMessage(progressLabel + "  |  " + progressDone + " of " + progressTotal + "  |  "
                + (progressDone * 100 / Math.max(1, progressTotal)) + "%  |  "
                + (seconds / 60) + "m " + String.format(Locale.getDefault(), "%02d", seconds % 60) + "s", BLUE);
    }

    private void stopProgress() {
        progressHandler.removeCallbacks(progressTicker);
        if (progressBar != null) progressBar.setVisibility(View.GONE);
    }

    private void setBusy(boolean busy, String message, int color) {
        if (!busy) stopProgress();
        findButton.setEnabled(!busy);
        loadButton.setEnabled(!busy);
        refreshButton.setEnabled(!busy);
        findButton.setAlpha(busy ? 0.6f : 1f);
        loadButton.setAlpha(busy ? 0.6f : 1f);
        refreshButton.setAlpha(busy ? 0.6f : 1f);
        setMessage(message, color);
    }

    private void setMessage(String message, int color) {
        if (messageView != null) {
            messageView.setText(message);
            messageView.setTextColor(color);
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager manager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (manager != null) manager.hideSoftInputFromWindow(repositoriesField.getWindowToken(), 0);
            repositoriesField.clearFocus();
        } catch (Exception ignored) { }
    }

    private LinearLayout card() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(dp(17), dp(17), dp(17), dp(17));
        view.setBackground(shape(PANEL, LINE, 20));
        return view;
    }

    private void addSectionTitle(LinearLayout parent, String title, String subtitle) {
        parent.addView(text(title, 18, TEXT, true));
        parent.addView(text(subtitle, 12, MUTED, false), margin(0, 4, 0, 10));
    }

    private void addLabel(LinearLayout parent, String label) {
        TextView view = text(label, 10, MUTED, true);
        view.setLetterSpacing(0.07f);
        parent.addView(view, margin(0, 11, 0, 6));
    }

    private TextView addStat(LinearLayout row, String label, int index) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(10), dp(10), dp(7), dp(10));
        box.setBackground(shape(PANEL_ALT, LINE, 13));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(67), 1);
        if (index > 0) params.leftMargin = dp(6);
        row.addView(box, params);
        TextView value = text("0", 21, TEXT, true);
        box.addView(value);
        TextView caption = text(label, 9, MUTED, true);
        caption.setLetterSpacing(0.06f);
        box.addView(caption, margin(0, 2, 0, 0));
        return value;
    }

    private EditText input(String hint, boolean multiline) {
        EditText field = new EditText(this);
        field.setSingleLine(!multiline);
        field.setTextSize(13);
        field.setTextColor(TEXT);
        field.setHintTextColor(MUTED);
        field.setHint(hint);
        field.setPadding(dp(12), dp(10), dp(12), dp(10));
        field.setBackground(shape(PANEL_ALT, LINE, 13));
        if (!multiline) field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        else field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return field;
    }

    private Button button(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(primary ? BG : TEXT);
        button.setMinHeight(dp(44));
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setBackground(shape(primary ? MINT : PANEL_ALT, primary ? MINT : LINE, 13));
        return button;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return view;
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int withAlpha(int color, int alpha) { return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)); }

    private LinearLayout.LayoutParams fullButtonParams() {
        return new LinearLayout.LayoutParams(-1, dp(48));
    }

    private LinearLayout.LayoutParams margin(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}

