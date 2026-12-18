package finder;

import finder.JavaSourceFinder.AnalysisOutput;
import finder.config.FinderConfig;
import finder.json.JsonSerializer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        int exitCode = run();
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    public static int run() {
        return run(FinderConfig.DEFAULT_SETTINGS_PATH);
    }

    public static int run(Path settingsPath) {
        FinderConfig config;
        try {
            config = FinderConfig.loadFromFile(settingsPath);
        } catch (IllegalArgumentException e) {
            System.err.println("오류: " + e.getMessage());
            return 1;
        } catch (IOException e) {
            System.err.println("설정 파일 읽기 오류: " + e.getMessage());
            return 2;
        }

        try {
            JavaSourceFinder finder = new JavaSourceFinder();
            AnalysisOutput output = finder.analyze(config);

            for (String diag : output.parseDiagnostics()) {
                System.err.println("[WARN] 구문 오류 감지: " + diag);
            }
            for (String warn : output.warnings()) {
                System.err.println("[WARN] " + warn);
            }

            String json = JsonSerializer.toJson(output.tree());
            if (config.outputPath() != null) {
                Path outPath = config.outputPath();
                if (outPath.getParent() != null) {
                    Files.createDirectories(outPath.getParent());
                }
                Files.writeString(outPath, json + System.lineSeparator(), StandardCharsets.UTF_8);
                System.err.println("JSON 저장 완료: " + outPath);
            } else {
                System.out.println(json);
            }
            return 0;
        } catch (IllegalArgumentException e) {
            System.err.println("오류: " + e.getMessage());
            return 1;
        } catch (IOException e) {
            System.err.println("파일 처리 오류: " + e.getMessage());
            return 2;
        } catch (Exception e) {
            System.err.println("예기치 않은 오류: " + e.getMessage());
            return 2;
        }
    }
}
