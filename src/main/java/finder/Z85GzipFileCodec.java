package finder;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.*;

public class Z85GzipFileCodec {

    // Z85 표준 문자셋 (85개)
    private static final String Z85_CHARS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ.-:+=^!/*?&<>()[]{}@%$#";

    private static final int[] DECODER_MAP = new int[128];

    static {
        Arrays.fill(DECODER_MAP, -1);
        for (int i = 0; i < Z85_CHARS.length(); i++) {
            DECODER_MAP[Z85_CHARS.charAt(i)] = i;
        }
    }

    /**
     * [메소드 1] 여러 파일 경로를 입력받아 하나로 묶은 뒤 Gzip 압축 및 Z85 인코딩하여 문자열로 반환합니다.
     *
     * @param filePaths 압축할 파일 경로 리스트
     * @return Gzip 압축 후 Z85로 인코딩된 문자열
     */
    public static String compressAndEncodeFiles(List<Path> filePaths) throws IOException {
        if (filePaths == null || filePaths.isEmpty()) {
            throw new IllegalArgumentException("압축할 파일 경로가 비어 있습니다.");
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        // 1. 여러 파일의 이름과 내용을 유지하기 위해 ZipOutputStream으로 묶고, 바깥을 GZIPOutputStream으로 압축
        // (단일 파일만 압축할 목적이면 내부에 1개 파일만 들어감)
        try (GZIPOutputStream gzos = new GZIPOutputStream(baos);
                ZipOutputStream zos = new ZipOutputStream(gzos, StandardCharsets.UTF_8)) {

            // 이미 Gzip이 압축을 수행하므로 Zip 단계에서는 속도 향상을 위해 무압축(STORED) 또는 기본 레벨 사용
            for (Path filePath : filePaths) {
                if (!Files.exists(filePath) || Files.isDirectory(filePath)) {
                    throw new FileNotFoundException("유효하지 않은 파일 경로입니다: " + filePath);
                }

                ZipEntry entry = new ZipEntry(filePath.getFileName().toString());
                zos.putNextEntry(entry);
                Files.copy(filePath, zos);
                zos.closeEntry();
            }
        }

        byte[] compressedBytes = baos.toByteArray();

        // 2. Z85 규격(입력 바이트가 4의 배수여야 함)을 맞추기 위해 0x00 패딩 추가
        // (Gzip과 Zip 포맷은 자체 EOF 정보를 가지므로 해제 시 뒤쪽 0x00 패딩은 자동 무시됨)
        int remainder = compressedBytes.length % 4;
        if (remainder != 0) {
            int paddingLength = 4 - remainder;
            compressedBytes = Arrays.copyOf(compressedBytes, compressedBytes.length + paddingLength);
        }

        // 3. Z85 인코딩 수행
        return encodeZ85(compressedBytes);
    }

    /**
     * [메소드 2] Gzip으로 압축된 Z85 텍스트를 입력받아 지정된 폴더에 원래 파일들로 압축 해제합니다.
     *
     * @param z85Text   Z85로 인코딩된 압축 데이터
     * @param outputDir 압축을 해제할 대상 디렉토리 경로
     */
    public static void decodeAndExtractToDirectory(String z85Text, Path outputDir) throws IOException {
        if (z85Text == null || z85Text.isEmpty()) {
            throw new IllegalArgumentException("입력된 Z85 문자열이 비어 있습니다.");
        }

        // 1. Z85 디코딩 -> Gzip 압축 바이트 배열 복원
        byte[] gzipBytes = decodeZ85(z85Text);

        // 출력 디렉토리 생성
        if (Files.exists(outputDir)) {
            try (Stream<Path> walk = Files.walk(outputDir)) {
                walk.sorted(Comparator.reverseOrder())
                        .forEach(path -> {
                            try {
                                Files.delete(path);
                            } catch (IOException e) {
                                throw new RuntimeException("삭제 실패: " + path, e);
                            }
                        });
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        Files.createDirectories(outputDir);

        // 2. Gzip 압축 해제 및 내부 파일 추출
        try (ByteArrayInputStream bais = new ByteArrayInputStream(gzipBytes);
                GZIPInputStream gzis = new GZIPInputStream(bais);
                ZipInputStream zis = new ZipInputStream(gzis, StandardCharsets.UTF_8)) {

            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                // Path Traversal(Zip Slip) 보안 취약점 방지
                Path targetPath = outputDir.resolve(entry.getName()).normalize();
                if (!targetPath.startsWith(outputDir.normalize())) {
                    throw new IOException("잘못된 파일 경로가 포함되어 있습니다: " + entry.getName());
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(targetPath);
                } else {
                    if (targetPath.getParent() != null) {
                        Files.createDirectories(targetPath.getParent());
                    }
                    // Java 11 호환: InputStream.transferTo 사용 (Java 9+ 지원)
                    try (OutputStream os = Files.newOutputStream(targetPath,
                            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                        zis.transferTo(os);
                    }
                }
                zis.closeEntry();
            }
        }
    }

    // --- Z85 인코딩 내부 구현 ---
    private static String encodeZ85(byte[] data) {
        if (data.length % 4 != 0) {
            throw new IllegalArgumentException("Z85 인코딩 입력 바이트는 4의 배수여야 합니다.");
        }

        StringBuilder sb = new StringBuilder((data.length / 4) * 5);
        char[] encodedBlock = new char[5];

        for (int i = 0; i < data.length; i += 4) {
            // 4바이트를 부호 없는 32비트 정수로 결합 (Big-Endian)
            long value = ((long) (data[i] & 0xFF) << 24)
                    | ((long) (data[i + 1] & 0xFF) << 16)
                    | ((long) (data[i + 2] & 0xFF) << 8)
                    | ((long) (data[i + 3] & 0xFF));

            // 85진수로 변환 (뒤에서부터 채움)
            for (int j = 4; j >= 0; j--) {
                encodedBlock[j] = Z85_CHARS.charAt((int) (value % 85));
                value /= 85;
            }
            sb.append(encodedBlock);
        }

        return sb.toString();
    }

    // --- Z85 디코딩 내부 구현 ---
    private static byte[] decodeZ85(String z85Encoded) {
        int length = z85Encoded.length();
        if (length % 5 != 0) {
            throw new IllegalArgumentException("Z85 문자열의 길이는 반드시 5의 배수여야 합니다.");
        }

        byte[] decoded = new byte[(length / 5) * 4];
        int outIdx = 0;

        for (int i = 0; i < length; i += 5) {
            long value = 0;
            for (int j = 0; j < 5; j++) {
                char c = z85Encoded.charAt(i + j);
                if (c >= 128 || DECODER_MAP[c] == -1) {
                    throw new IllegalArgumentException("유효하지 않은 Z85 문자 포함: " + c);
                }
                value = value * 85 + DECODER_MAP[c];
            }

            decoded[outIdx++] = (byte) ((value >>> 24) & 0xFF);
            decoded[outIdx++] = (byte) ((value >>> 16) & 0xFF);
            decoded[outIdx++] = (byte) ((value >>> 8) & 0xFF);
            decoded[outIdx++] = (byte) (value & 0xFF);
        }

        return decoded;
    }

    private static void testDecode() {

        try {
            Path extractDir = Paths.get("/Users/wonsama/Documents/GitHub/java-source-finder/output");
            Path filePath = Paths.get("/Users/wonsama/Documents/GitHub/singlepage/.agents/scripts/z85-io/z85-enc.md");
            String z85Result = Files.readString(filePath, StandardCharsets.UTF_8);

            decodeAndExtractToDirectory(z85Result, extractDir);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @SuppressWarnings("unused")
    private static void testEncode() {

        try {
            // 1. 테스트용 임시 파일 2개 생성
            Path tempDir = Files.createTempDirectory("z85_test_");
            Path file1 = tempDir.resolve("hello.txt");
            Path file2 = tempDir.resolve("data.json");

            Files.writeString(file1, "안녕하세요! Java 11 Z85 + Gzip 테스트입니다.", StandardCharsets.UTF_8);
            Files.writeString(file2, "{\"status\": \"ok\", \"count\": 123}", StandardCharsets.UTF_8);

            // 2. 여러 파일 압축 및 Z85 인코딩
            List<Path> inputFiles = List.of(file1, file2);
            String z85Result = compressAndEncodeFiles(inputFiles);

            System.out.println("=== 생성된 Z85 압축 텍스트 (앞 100자) ===");
            System.out.println(z85Result.substring(0, Math.min(100, z85Result.length())) + "...");
            System.out.println("전체 길이: " + z85Result.length() + "자\n");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void testMove() {
        try {
            Path outputDir = Paths.get("/Users/wonsama/Documents/GitHub/java-source-finder/output");
            Path htmlDir = outputDir.resolve("html");

            if (!Files.exists(outputDir) || !Files.isDirectory(outputDir)) {
                throw new FileNotFoundException("output 디렉토리가 존재하지 않습니다: " + outputDir);
            }

            // 기존 output/html 디렉토리가 있으면 초기화
            if (Files.exists(htmlDir)) {
                try (Stream<Path> walk = Files.walk(htmlDir)) {
                    walk.sorted(Comparator.reverseOrder())
                            .forEach(path -> {
                                try {
                                    Files.delete(path);
                                } catch (IOException e) {
                                    throw new UncheckedIOException("삭제 실패: " + path, e);
                                }
                            });
                }
            }
            Files.createDirectories(htmlDir);

            // 앱 폴더 패턴: 예) 1_erd.min.html -> 1_erd/, 7_minisheets.min.js -> 7_minisheets/
            Pattern appFilePattern = Pattern.compile("^(\\d+_[^.]+)\\..+$");

            int copiedCount = 0;
            try (Stream<Path> entries = Files.list(outputDir)) {
                List<Path> files = entries
                        .filter(Files::isRegularFile)
                        .sorted()
                        .toList();

                for (Path srcFile : files) {
                    String fileName = srcFile.getFileName().toString();
                    Path targetDir;

                    if (fileName.startsWith("index.")) {
                        targetDir = htmlDir;
                    } else if (fileName.startsWith("common.") || "apps.js".equals(fileName)) {
                        targetDir = htmlDir.resolve("common");
                    } else {
                        Matcher matcher = appFilePattern.matcher(fileName);
                        if (matcher.matches()) {
                            targetDir = htmlDir.resolve(matcher.group(1));
                        } else {
                            targetDir = htmlDir;
                        }
                    }

                    Files.createDirectories(targetDir);
                    Path targetFile = targetDir.resolve(fileName);
                    Files.copy(srcFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
                    copiedCount++;
                }
            }

            System.out.println("singlepage 구조 복사 완료 (" + copiedCount + "개 파일) -> " + htmlDir);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // --- 동작 테스트용 Main 메소드 ---
    public static void main(String[] args) throws IOException {

        testDecode();
        testMove();
    }
}
