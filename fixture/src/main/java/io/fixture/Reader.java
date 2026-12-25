package io.fixture;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Process;
import android.widget.TextView;

public class Reader extends Activity {
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        TextView text = new TextView(this);
        Intent intent = getIntent();
        boolean grant = intent.getData() != null && checkUriPermission(intent.getData(),
            Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            == PackageManager.PERMISSION_GRANTED;
        text.setText(getPackageName() + "\n" + intent.getType() + "\nread grant = " + grant);
        setContentView(text);
        if (grant && "io.fixture.first.samples".equals(intent.getData().getAuthority())) {
            try (java.io.InputStream in = getContentResolver().openInputStream(intent.getData())) {
                if (in != null && in.read() == 68) android.util.Log.i("GuardFixture", getPackageName() + " received " + intent.getType());
            } catch (Exception e) { throw new IllegalStateException(e); }
        }
    }
}
