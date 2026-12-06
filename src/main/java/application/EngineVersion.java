package application;

/** Packaged Maven version; development classpaths deliberately have no release identity. */
public final class EngineVersion {
    private EngineVersion() {}
    public static String current() {
        String version = EngineVersion.class.getPackage().getImplementationVersion();
        return version == null ? "development" : version;
    }
}
