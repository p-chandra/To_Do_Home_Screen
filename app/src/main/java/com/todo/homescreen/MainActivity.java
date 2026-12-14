package com.todo.homescreen;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String TASKS = "tasks";
    private static final String ALIGNMENT = "alignment";
    private static final String LOCK_PLACEMENT = "lock_placement";
    private static final int LOCK_MIN_TOP = 10;
    private static final int LOCK_MAX_TOP = 65;
    private static final int LOCK_DEFAULT_TOP = 34;
    private static final int[] ALIGNMENTS = {Gravity.LEFT, Gravity.CENTER_HORIZONTAL, Gravity.RIGHT};
    private SharedPreferences preferences;
    private final List<JSONObject> tasks = new ArrayList<>();
    private LinearLayout checklist;
    private TextView emptyHint;
    private int alignment;
    private int dragPreviewIndex = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences("checklist", MODE_PRIVATE);
        alignment = preferences.getInt(ALIGNMENT, 0);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setFocusableInTouchMode(true);
        screen.setPadding(dp(20), dp(16), dp(20), dp(16));

        if (Build.VERSION.SDK_INT >= 30) {
            screen.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(safe.left + dp(20), safe.top + dp(16),
                        safe.right + dp(20), safe.bottom + dp(16));
                return WindowInsets.CONSUMED;
            });
            getWindow().setDecorFitsSystemWindows(false);
        }

        TextView title = new ChecklistTitle();
        title.setText(R.string.app_name);
        title.setTextSize(32);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) {
            title.setAccessibilityHeading(true);
        }
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button apply = new Button(this);
        apply.setText(R.string.apply_wallpaper);
        apply.setOnClickListener(view -> previewLockWallpaper(apply));
        header.addView(apply);
        screen.addView(header);

        checklist = new LinearLayout(this);
        checklist.setOrientation(LinearLayout.VERTICAL);
        checklist.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottom - top != oldBottom - oldTop) {
                fitRowsToScreen();
            }
        });
        checklist.setOnClickListener(view -> focusLastDraft());
        checklist.setOnDragListener((view, event) -> handleTaskDrag(event));
        screen.addView(checklist, new LinearLayout.LayoutParams(-1, 0, 1));

        emptyHint = new TextView(this);
        emptyHint.setText(R.string.empty_hint);
        emptyHint.setTextSize(16);
        emptyHint.setGravity(Gravity.CENTER_VERTICAL);
        emptyHint.setMinHeight(dp(48));
        emptyHint.setOnClickListener(view -> focusLastDraft());
        checklist.addView(emptyHint);
        title.setOnClickListener(view -> cycleAlignment(title));
        title.setOnLongClickListener(view -> {
            clearCompletedTasks();
            return true;
        });
        updateTitleDescription(title);

        setContentView(screen);
        loadTasks();
        screen.requestFocus();
    }

    private final class ChecklistTitle extends TextView {
        private static final long CLEAR_HOLD_MS = 3000;
        private final int touchSlop = ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private final Runnable clearOnHold = () -> {
            setPressed(false);
            performLongClick();
        };

        ChecklistTitle() {
            super(MainActivity.this);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    setPressed(true);
                    postDelayed(clearOnHold, CLEAR_HOLD_MS);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (event.getX() < -touchSlop || event.getX() >= getWidth() + touchSlop
                            || event.getY() < -touchSlop || event.getY() >= getHeight() + touchSlop) {
                        cancelHold();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    boolean tap = isPressed() && event.getEventTime() - event.getDownTime()
                            < ViewConfiguration.getLongPressTimeout();
                    cancelHold();
                    if (tap) {
                        performClick();
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_POINTER_DOWN:
                    cancelHold();
                    break;
                default:
                    break;
            }
            return true;
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelHold();
            super.onDetachedFromWindow();
        }

        private void cancelHold() {
            removeCallbacks(clearOnHold);
            setPressed(false);
        }
    }

    private void clearCompletedTasks() {
        int removed = 0;
        boolean removedFocusedRow = false;
        for (int i = tasks.size() - 1; i >= 0; i--) {
            if (!tasks.get(i).optBoolean("done")) {
                continue;
            }
            removedFocusedRow |= checklist.getChildAt(i).hasFocus();
            tasks.remove(i);
            checklist.removeViewAt(i);
            removed++;
        }

        if (removed == 0) {
            Toast.makeText(this, R.string.no_completed_tasks, Toast.LENGTH_SHORT).show();
            return;
        }
        saveTasks();
        if (tasks.isEmpty()) {
            checklist.addView(emptyHint);
        }
        if (removedFocusedRow) {
            getSystemService(InputMethodManager.class)
                    .hideSoftInputFromWindow(checklist.getWindowToken(), 0);
        }
        fitRowsToScreen();
        String message = getResources().getQuantityString(R.plurals.completed_tasks_cleared,
                removed, removed);
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void cycleAlignment(TextView title) {
        alignment = (alignment + 1) % ALIGNMENTS.length;
        preferences.edit().putInt(ALIGNMENT, alignment).apply();
        for (int i = 0; i < tasks.size(); i++) {
            alignTaskRow((LinearLayout) checklist.getChildAt(i), editorAt(i));
        }
        updateTitleDescription(title);
        Toast.makeText(this, alignmentLabel(), Toast.LENGTH_SHORT).show();
    }

    private String alignmentLabel() {
        return getResources().getStringArray(R.array.checklist_alignments)[alignment];
    }

    private void updateTitleDescription(TextView title) {
        title.setContentDescription(getString(R.string.title_alignment, alignmentLabel()));
    }

    private void previewLockWallpaper(Button apply) {
        WallpaperManager wallpaper = WallpaperManager.getInstance(this);
        if (Build.VERSION.SDK_INT < 24
                || !wallpaper.isWallpaperSupported() || !wallpaper.isSetWallpaperAllowed()) {
            Toast.makeText(this, R.string.wallpaper_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(8), dp(24), dp(8));

        ImageView preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setContentDescription(getString(R.string.wallpaper_preview));
        panel.addView(preview, new LinearLayout.LayoutParams(-1, dp(280)));

        TextView placement = new TextView(this);
        panel.addView(placement);

        SeekBar slider = new SeekBar(this);
        slider.setContentDescription(getString(R.string.wallpaper_placement));
        slider.setMax(LOCK_MAX_TOP - LOCK_MIN_TOP);
        slider.setProgress(preferences.getInt(LOCK_PLACEMENT, LOCK_DEFAULT_TOP) - LOCK_MIN_TOP);
        panel.addView(slider, new LinearLayout.LayoutParams(-1, -2));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                updateWallpaperPreview(preview, placement, LOCK_MIN_TOP + progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        updateWallpaperPreview(preview, placement, LOCK_MIN_TOP + slider.getProgress());

        new AlertDialog.Builder(this)
                .setTitle(R.string.wallpaper_placement)
                .setView(panel)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.apply_wallpaper, (dialog, button) -> {
                    int top = LOCK_MIN_TOP + slider.getProgress();
                    preferences.edit().putInt(LOCK_PLACEMENT, top).apply();
                    applyLockWallpaper(apply, wallpaper, top);
                })
                .show();
    }

    private void updateWallpaperPreview(ImageView preview, TextView label, int top) {
        preview.setImageBitmap(renderWallpaper(top, 480));
        label.setText(getString(R.string.wallpaper_offset, top));
    }

    @android.annotation.TargetApi(24)
    private void applyLockWallpaper(Button apply, WallpaperManager wallpaper, int top) {
        Bitmap image = renderWallpaper(top, 2560);
        apply.setEnabled(false);
        new Thread(() -> {
            boolean applied;
            try {
                applied = wallpaper.setBitmap(image, null, false, WallpaperManager.FLAG_LOCK) != 0;
            } catch (IOException | IllegalArgumentException | SecurityException failure) {
                applied = false;
            } finally {
                image.recycle();
            }
            int message = applied ? R.string.wallpaper_applied : R.string.wallpaper_failed;
            runOnUiThread(() -> {
                apply.setEnabled(true);
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            });
        }, "checklist-wallpaper").start();
    }

    private Bitmap renderWallpaper(int topPercent, int maxImageHeight) {
        Rect bounds;
        if (Build.VERSION.SDK_INT >= 30) {
            bounds = getWindowManager().getMaximumWindowMetrics().getBounds();
        } else {
            android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
            bounds = new Rect(0, 0, metrics.widthPixels, metrics.heightPixels);
        }
        int displayWidth = Math.min(bounds.width(), bounds.height());
        int displayHeight = Math.max(bounds.width(), bounds.height());
        float imageScale = Math.min(1f, (float) maxImageHeight / displayHeight);
        int width = Math.max(1, Math.round(displayWidth * imageScale));
        int height = Math.max(1, Math.round(displayHeight * imageScale));

        int contentWidth = Math.round(displayWidth * 0.78f);
        int horizontalGravity = ALIGNMENTS[alignment];
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        TextView heading = new TextView(this);
        heading.setText(R.string.app_name);
        heading.setTextSize(32);
        heading.setGravity(horizontalGravity);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextColor(Color.WHITE);
        heading.setPadding(0, 0, 0, dp(12));
        page.addView(heading, new LinearLayout.LayoutParams(-1, -2));

        for (JSONObject task : tasks) {
            if (isBlank(task)) {
                continue;
            }
            boolean checked = task.optBoolean("done");
            TextView row = new TextView(this);
            row.setText(task.optString("text"));
            row.setTextColor(checked ? 0xFFADB7C5 : Color.WHITE);
            row.setTextSize(18);
            row.setMaxWidth(Math.max(1, contentWidth - dp(30)));
            row.setPadding(0, dp(4), 0, dp(4));
            if (checked) {
                row.setPaintFlags(row.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            }

            TextView marker = new TextView(this);
            marker.setText(checked ? "☑" : "☐");
            marker.setTextColor(row.getCurrentTextColor());
            marker.setTextSize(18);
            marker.setPadding(0, dp(4), 0, dp(4));

            LinearLayout line = new LinearLayout(this);
            line.setLayoutDirection(alignment == 2 ? View.LAYOUT_DIRECTION_RTL
                    : View.LAYOUT_DIRECTION_LTR);
            line.setGravity(horizontalGravity | Gravity.TOP);
            marker.setGravity(Gravity.CENTER_HORIZONTAL);
            line.addView(marker, new LinearLayout.LayoutParams(dp(30), -2));
            line.addView(row, new LinearLayout.LayoutParams(-2, -2));
            page.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }

        page.measure(View.MeasureSpec.makeMeasureSpec(contentWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int contentHeight = page.getMeasuredHeight();
        page.layout(0, 0, contentWidth, contentHeight);

        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        canvas.drawColor(0xFF171E29);
        float top = topPercent / 100f;
        float contentScale = Math.min(imageScale, displayHeight * (0.79f - top) * imageScale / contentHeight);
        float freeWidth = width - contentWidth * contentScale;
        float left = width * 0.08f;
        float x = alignment == 0 ? left : alignment == 1 ? freeWidth / 2 : freeWidth - left;
        canvas.translate(x, height * top);
        canvas.scale(contentScale, contentScale);
        page.draw(canvas);
        return image;
    }

    private void loadTasks() {
        try {
            JSONArray saved = new JSONArray(preferences.getString(TASKS, "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject task = saved.optJSONObject(i);
                if (task != null) {
                    addRow(task, tasks.size());
                }
            }
        } catch (JSONException invalidData) {
            // An unreadable saved list starts as an empty checklist.
        }
    }

    private void focusLastDraft() {
        int last = tasks.size() - 1;
        if (last >= 0 && isBlank(tasks.get(last))) {
            focusEditor(editorAt(last));
            return;
        }
        focusEditor(addRow(new JSONObject(), tasks.size()));
    }

    private void focusNextRow(LinearLayout row, JSONObject task) {
        if (isBlank(task)) {
            return;
        }
        int next = checklist.indexOfChild(row) + 1;
        EditText nextEditor = next < tasks.size() && isBlank(tasks.get(next))
                ? editorAt(next) : addRow(new JSONObject(), next);
        focusEditor(nextEditor);
    }

    private EditText editorAt(int index) {
        LinearLayout row = (LinearLayout) checklist.getChildAt(index);
        return (EditText) row.getChildAt(1);
    }

    private boolean isBlank(JSONObject task) {
        return task.optString("text").trim().isEmpty();
    }

    private void focusEditor(EditText editor) {
        editor.requestFocus();
        editor.setSelection(editor.length());
        editor.post(() -> {
            if (editor.hasFocus()) {
                getSystemService(InputMethodManager.class)
                        .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private EditText addRow(JSONObject task, int index) {
        if (tasks.isEmpty()) {
            checklist.removeView(emptyHint);
        }
        tasks.add(index, task);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);

        CheckBox checkbox = new CheckBox(this);
        checkbox.setGravity(Gravity.CENTER_VERTICAL);
        checkbox.setChecked(task.optBoolean("done"));
        checkbox.setOnLongClickListener(view -> startTaskDrag(row));
        row.addView(checkbox, new LinearLayout.LayoutParams(dp(48), -1));

        EditText editor = new TaskEditor(row);
        editor.setSingleLine(true);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editor.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        editor.setTextSize(18);
        editor.setBackground(null);
        editor.setPadding(0, 0, 0, 0);
        editor.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        editor.setHint(R.string.task_hint);
        editor.setText(task.optString("text"));
        updateCheckboxLabel(checkbox, editor.getText());
        updateStrikeThrough(editor, checkbox.isChecked());
        row.addView(editor, new LinearLayout.LayoutParams(0, -1, 1));
        alignTaskRow(row, editor);
        checklist.addView(row, index, new LinearLayout.LayoutParams(-1, dp(48)));
        fitRowsToScreen();

        editor.setOnEditorActionListener((view, action, event) -> {
            if (event != null) {
                if (event.getKeyCode() != KeyEvent.KEYCODE_ENTER
                        && event.getKeyCode() != KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    return false;
                }
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    focusNextRow(row, task);
                }
                return true;
            }
            if (action == EditorInfo.IME_ACTION_NEXT) {
                focusNextRow(row, task);
                return true;
            }
            return false;
        });
        editor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                setValue(task, "text", text.toString());
                updateCheckboxLabel(checkbox, text);
                saveTasks();
            }

            @Override
            public void afterTextChanged(Editable text) {}
        });
        checkbox.setOnCheckedChangeListener((button, checked) -> {
            updateStrikeThrough(editor, checked);
            setValue(task, "done", checked);
            saveTasks();
        });
        return editor;
    }

    private boolean startTaskDrag(LinearLayout row) {
        if (tasks.size() < 2) {
            return true;
        }
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(row);
        boolean started = Build.VERSION.SDK_INT >= 24
                ? row.startDragAndDrop(null, shadow, row, 0)
                : row.startDrag(null, shadow, row, 0);
        if (started) {
            row.setAlpha(0f);
        }
        return true;
    }

    private boolean handleTaskDrag(DragEvent event) {
        if (!(event.getLocalState() instanceof LinearLayout row)
                || row.getParent() != checklist) {
            return false;
        }
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_LOCATION:
                previewTaskDrop(row, taskDropIndex(row, event.getY()));
                break;
            case DragEvent.ACTION_DRAG_EXITED:
                previewTaskDrop(row, checklist.indexOfChild(row));
                break;
            case DragEvent.ACTION_DROP:
                int target = taskDropIndex(row, event.getY());
                resetTaskDragPreview();
                moveTaskRow(row, target);
                row.setAlpha(1f);
                break;
            case DragEvent.ACTION_DRAG_ENDED:
                resetTaskDragPreview();
                row.setAlpha(1f);
                break;
            default:
                break;
        }
        return true;
    }

    private int taskDropIndex(LinearLayout row, float dropY) {
        int target = 0;
        for (int i = 0; i < tasks.size(); i++) {
            View other = checklist.getChildAt(i);
            if (other != row && dropY >= other.getTop() + other.getHeight() / 2f) {
                target++;
            }
        }
        return target;
    }

    private void previewTaskDrop(LinearLayout row, int target) {
        if (target == dragPreviewIndex) {
            return;
        }
        dragPreviewIndex = target;
        int from = checklist.indexOfChild(row);
        int rowHeight = row.getHeight();
        for (int i = 0; i < tasks.size(); i++) {
            if (i == from) {
                continue;
            }
            int offset = 0;
            if (i > from && i <= target) {
                offset = -rowHeight;
            } else if (i < from && i >= target) {
                offset = rowHeight;
            }
            View neighbor = checklist.getChildAt(i);
            neighbor.animate().translationY(offset).setDuration(160).start();
        }
    }

    private void resetTaskDragPreview() {
        dragPreviewIndex = -1;
        for (int i = 0; i < checklist.getChildCount(); i++) {
            View row = checklist.getChildAt(i);
            row.animate().cancel();
            row.setTranslationY(0);
        }
    }

    private void moveTaskRow(LinearLayout row, int to) {
        int from = checklist.indexOfChild(row);
        if (to == from) {
            return;
        }

        View focused = row.findFocus();
        tasks.add(to, tasks.remove(from));
        checklist.removeViewAt(from);
        checklist.addView(row, to);
        if (focused != null) {
            focused.requestFocus();
        }
        saveTasks();
    }

    private void alignTaskRow(LinearLayout row, EditText editor) {
        boolean rightAligned = alignment == 2;
        row.setLayoutDirection(rightAligned ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.getChildAt(0).setPivotX(rightAligned ? dp(48) : 0);
        editor.setGravity(ALIGNMENTS[alignment] | Gravity.CENTER_VERTICAL);
    }

    private void fitRowsToScreen() {
        int availableHeight = checklist.getHeight();
        if (tasks.isEmpty() || availableHeight == 0) {
            return;
        }

        float normalTextSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 18,
                getResources().getDisplayMetrics());
        int normalRowHeight = Math.max(dp(48), Math.round(normalTextSize * 1.5f));
        int rowHeight = Math.min(normalRowHeight, availableHeight / tasks.size());
        float textSize = normalTextSize * rowHeight / normalRowHeight;
        float checkboxScale = Math.min(1f, (float) rowHeight / dp(40));

        for (int i = 0; i < tasks.size(); i++) {
            LinearLayout row = (LinearLayout) checklist.getChildAt(i);
            if (row.getLayoutParams().height != rowHeight) {
                row.getLayoutParams().height = rowHeight;
                row.requestLayout();
            }
            View checkbox = row.getChildAt(0);
            checkbox.setScaleX(checkboxScale);
            checkbox.setScaleY(checkboxScale);
            editorAt(i).setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize);
        }
    }

    private void removeEmptyRow(LinearLayout row) {
        int index = checklist.indexOfChild(row);
        if (index < 0) {
            return;
        }
        tasks.remove(index);
        checklist.removeViewAt(index);
        saveTasks();

        if (tasks.isEmpty()) {
            checklist.addView(emptyHint);
            getSystemService(InputMethodManager.class)
                    .hideSoftInputFromWindow(checklist.getWindowToken(), 0);
            return;
        }
        fitRowsToScreen();
        focusEditor(editorAt(Math.max(0, index - 1)));
    }

    private final class TaskEditor extends EditText {
        private final LinearLayout row;

        TaskEditor(LinearLayout row) {
            super(MainActivity.this);
            this.row = row;
        }

        @Override
        public boolean onDragEvent(DragEvent event) {
            // Let the checklist handle row moves even when the drop is over the text editor.
            if (event.getLocalState() instanceof LinearLayout) {
                return false;
            }
            return super.onDragEvent(event);
        }

        private boolean removeIfEmpty() {
            if (length() != 0) {
                return false;
            }
            removeEmptyRow(row);
            return true;
        }

        @Override
        public boolean onKeyDown(int keyCode, KeyEvent event) {
            if (keyCode == KeyEvent.KEYCODE_DEL && removeIfEmpty()) {
                return true;
            }
            return super.onKeyDown(keyCode, event);
        }

        @Override
        public InputConnection onCreateInputConnection(EditorInfo attributes) {
            InputConnection connection = super.onCreateInputConnection(attributes);
            if (connection == null) {
                return null;
            }
            return new InputConnectionWrapper(connection, false) {
                @Override
                public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                    if (beforeLength > 0 && afterLength == 0 && removeIfEmpty()) {
                        return true;
                    }
                    return super.deleteSurroundingText(beforeLength, afterLength);
                }

                @Override
                public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
                    if (beforeLength > 0 && afterLength == 0 && removeIfEmpty()) {
                        return true;
                    }
                    return super.deleteSurroundingTextInCodePoints(beforeLength, afterLength);
                }
            };
        }
    }

    private void updateCheckboxLabel(CheckBox checkbox, CharSequence text) {
        checkbox.setContentDescription(text.length() == 0 ? getString(R.string.task_hint) : text);
    }

    private void updateStrikeThrough(EditText editor, boolean checked) {
        int flags = editor.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG;
        editor.setPaintFlags(checked ? flags | Paint.STRIKE_THRU_TEXT_FLAG : flags);
    }

    private void setValue(JSONObject task, String key, Object value) {
        try {
            task.put(key, value);
        } catch (JSONException invalidValue) {
            throw new IllegalStateException(invalidValue);
        }
    }

    private void saveTasks() {
        JSONArray saved = new JSONArray();
        for (JSONObject task : tasks) {
            if (!isBlank(task)) {
                saved.put(task);
            }
        }
        preferences.edit().putString(TASKS, saved.toString()).apply();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
