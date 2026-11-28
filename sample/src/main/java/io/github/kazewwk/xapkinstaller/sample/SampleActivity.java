package io.github.kazewwk.xapkinstaller.sample;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

public class SampleActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView message = new TextView(this);
        message.setId(R.id.sample_message);
        message.setText(R.string.sample_message);
        message.setTextSize(24);
        message.setGravity(Gravity.CENTER);
        setContentView(message);
    }
}
