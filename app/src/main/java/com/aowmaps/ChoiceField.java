package com.aowmaps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * A form field that holds one number but is chosen from a list of "number - name" entries instead of being typed.
 * Looks like the other fields (underlined box); tapping it opens the list. When {@code allowOther} is set, the last
 * entry of the list lets the user type any number in min..max.
 */
final class ChoiceField {
    /** What the list shows. {@link #label} may depend on other fields, so the list is rebuilt each time it opens. */
    interface Source {
        int[] values();
        String label(int value);
    }

    private final Activity act;
    private final String dialogTitle;
    private final int min, max;
    private final boolean allowOther;
    private final Source source;
    private final EditText box;
    private int value;
    private Runnable onChange;

    ChoiceField(Activity act, LinearLayout parent, String label, String dialogTitle, int value,
                int min, int max, boolean allowOther, Source source) {
        this.act = act;
        this.dialogTitle = dialogTitle;
        this.value = value;
        this.min = min;
        this.max = max;
        this.allowOther = allowOther;
        this.source = source;
        TextView tv = new TextView(act);
        tv.setText(label);
        parent.addView(tv);
        box = new EditText(act);
        box.setInputType(InputType.TYPE_NULL);
        box.setFocusable(false);
        box.setFocusableInTouchMode(false);
        box.setCursorVisible(false);
        box.setLongClickable(false);
        box.setSingleLine(false);                    // long names wrap instead of being cut off at the right edge
        box.setHorizontallyScrolling(false);
        box.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showList(); }
        });
        parent.addView(box);
        refresh();
    }

    int get() { return value; }

    /** Runs after the user picked a new value (not for {@link #refresh}). */
    void setOnChange(Runnable r) { onChange = r; }

    /** Redraws the text of the box (call when the labels depend on another field that changed). */
    void refresh() { box.setText(value + "  —  " + source.label(value)); }

    private void set(int v) {
        value = v;
        refresh();
        if (onChange != null) onChange.run();
    }

    private void showList() {
        final List<Integer> vals = new ArrayList<Integer>();
        for (int v : source.values()) vals.add(v);
        if (!vals.contains(value)) vals.add(0, value);          // the current value is always visible and selected
        final int n = vals.size();
        CharSequence[] items = new CharSequence[allowOther ? n + 1 : n];
        int checked = -1;
        for (int i = 0; i < n; i++) {
            int v = vals.get(i);
            items[i] = v + "  —  " + source.label(v);
            if (v == value) checked = i;
        }
        if (allowOther) items[n] = "Angka lain (ketik sendiri)...";
        new AlertDialog.Builder(act)
                .setTitle(dialogTitle)
                .setSingleChoiceItems(items, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        if (which >= n) askNumber(); else set(vals.get(which));
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void askNumber() {
        final EditText et = new EditText(act);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setText(String.valueOf(value));
        et.setSelectAllOnFocus(true);
        LinearLayout box2 = new LinearLayout(act);
        box2.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * act.getResources().getDisplayMetrics().density + 0.5f);
        box2.setPadding(pad, pad / 2, pad, 0);
        box2.addView(et);
        new AlertDialog.Builder(act)
                .setTitle(dialogTitle + " (" + min + "-" + max + ")")
                .setView(box2)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int v;
                        try { v = Integer.parseInt(et.getText().toString().trim()); }
                        catch (NumberFormatException e) { Toast.makeText(act, "Isi dengan angka", Toast.LENGTH_LONG).show(); return; }
                        if (v < min || v > max) {
                            Toast.makeText(act, "Harus " + min + "-" + max, Toast.LENGTH_LONG).show();
                            return;
                        }
                        set(v);
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }
}
