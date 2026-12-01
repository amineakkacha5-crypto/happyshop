package ci553.happyshop.utility;

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Resolves persistent application files from one stable root directory. */
public final class AppPaths {
    private static final Path DATA_ROOT = resolveDataRoot();

    private AppPaths() {}

    public static Path dataRoot() {
        return DATA_ROOT;
    }

    public static Path resolve(String relativePath) {
        Path path = Paths.get(relativePath);
        return (path.isAbsolute() ? path : DATA_ROOT.resolve(path)).normalize();
    }

    private static Path resolveDataRoot() {
        String configuredRoot = System.getProperty("happyshop.data.dir");
        if (configuredRoot != null && !configuredRoot.isBlank()) {
            return Paths.get(configuredRoot).toAbsolutePath().normalize();
        }

        try {
            URL locationUrl = AppPaths.class.getProtectionDomain().getCodeSource().getLocation();
            if (locationUrl != null) {
                Path location = Paths.get(locationUrl.toURI());
                Path directory = Files.isDirectory(location) ? location : location.getParent();
                for (Path candidate = directory; candidate != null; candidate = candidate.getParent()) {
                    if (Files.isRegularFile(candidate.resolve("pom.xml"))) {
                        return candidate.toAbsolutePath().normalize();
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Could not locate the HappyShop data directory: " + e.getMessage());
        }

        return Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
    }
}
