package top.ihomy.app.launcher;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import top.ihomy.app.MainActivity;

@RunWith(AndroidJUnit4.class)
public class LauncherEntryTest {
    @Test
    public void everyDesktopIconOpensTheSingleTaskMainActivityDirectly() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String prefix = context.getPackageName() + ".";
        Intent fromDesktop = new Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(context.getPackageName());
        Set<String> entries = new HashSet<>();

        // Include inactive icons without changing the icon selected on the device.
        for (ResolveInfo match : context.getPackageManager().queryIntentActivities(
                fromDesktop, PackageManager.MATCH_DISABLED_COMPONENTS)) {
            ActivityInfo alias = match.activityInfo;
            entries.add(alias.name);
            assertEquals(alias.name, MainActivity.class.getName(), alias.targetActivity);
            assertEquals(alias.name, ActivityInfo.LAUNCH_SINGLE_TASK, alias.launchMode);
            assertEquals(alias.name, (prefix + "WindowDarkLauncher").equals(alias.name), alias.enabled);
        }

        assertEquals(new HashSet<>(Arrays.asList(
            prefix + "WindowDarkLauncher", prefix + "WindowLightLauncher",
            prefix + "LeafDarkLauncher", prefix + "LeafLightLauncher")), entries);
    }
}
