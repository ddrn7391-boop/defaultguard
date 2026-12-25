package io.defaultguard;
import android.content.ComponentName;
interface IGuard {
    void destroy() = 16777114;
    String applyChoice(String mime, in ComponentName target, in ComponentName[] candidates, int match, int user) = 1;
}
