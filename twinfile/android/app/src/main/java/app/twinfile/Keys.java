package app.twinfile;

/** 클라우드 로그인용 앱 키. 값은 android/secrets.properties(깃에 올리지 않음)에서 빌드할 때 넣는다. */
final class Keys {
    static void apply() {
        Cloud.builtInId = orNull(BuildConfig.GOOGLE_ID);
        Cloud.builtInSecret = orNull(BuildConfig.GOOGLE_SECRET);
        Cloud.builtInMsId = orNull(BuildConfig.MS_ID);
    }

    private static String orNull(String s) { return s.isEmpty() ? null : s; }
}
