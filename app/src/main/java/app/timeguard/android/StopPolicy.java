package app.timeguard.android;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Stop only an explicitly selected application in the caller's Android user. */
final class StopPolicy {
  static final String SELF = "app.timeguard.android";
  static final int OK = 1, CHANGED = 2, DENIED = 3, UNCONFIRMED = 4;
  static final long MAX_REQUEST_MS = 1000;
  private static final Set<String> PROTECTED =
      new HashSet<>(
          Arrays.asList(
              SELF,
              "android",
              "com.android.phone",
              "com.android.server.telecom",
              "com.android.systemui",
              "com.android.dialer",
              "com.google.android.dialer",
              "com.android.emergency",
              "com.android.settings",
              "com.android.permissioncontroller",
              "com.google.android.permissioncontroller",
              "com.android.providers.telephony",
              "com.android.contacts",
              "moe.shizuku.privileged.api"));

  static boolean eligible(String pkg) {
    return pkg != null
        && pkg.length() <= 255
        && !PROTECTED.contains(pkg)
        && pkg.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+");
  }

  static boolean matches(String expected, String current, int user, int callerUid, long age) {
    return eligible(expected)
        && expected.equals(current)
        && user >= 0
        && callerUid >= 10000
        && user == callerUid / 100000
        && age >= 0
        && age <= MAX_REQUEST_MS;
  }

  private StopPolicy() {}
}
