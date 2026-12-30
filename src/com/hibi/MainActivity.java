package com.hibi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.List;

public class MainActivity extends Activity {
    private PlannerView view;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        view = new PlannerView(this);
        setContentView(view);
        hideBars();
    }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) hideBars();
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        return view.slideKey(e) || super.dispatchKeyEvent(e);
    }

    @Override
    protected void onResume() {
        super.onResume();
        view.resumed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.flush();
    }

    void askCity() {
        final EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setHint("City or postal code");
        field.setSingleLine(true);
        FrameLayout box = new FrameLayout(this);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, 0, pad, 0);
        box.addView(field);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Where are you?").setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Search", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        String q = field.getText().toString().trim();
                        if (q.length() > 1) search(q);
                    }
                }).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        field.requestFocus();
    }

    private void search(String query) {
        view.weather.search(query, new Weather.Found() {
            public void got(final List<Weather.Place> places, String error) {
                if (isFinishing()) return;
                if (error != null) { Toast.makeText(MainActivity.this, error, Toast.LENGTH_LONG).show(); return; }
                String[] names = new String[places.size()];
                for (int i = 0; i < names.length; i++) names[i] = places.get(i).name;
                new AlertDialog.Builder(MainActivity.this).setTitle("Which one?")
                        .setItems(names, new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) { view.weather.setPlace(places.get(which)); }
                        }).setNegativeButton("Cancel", null).show();
            }
        });
    }
}
