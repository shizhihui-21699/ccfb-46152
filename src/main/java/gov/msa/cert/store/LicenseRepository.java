package gov.msa.cert.store;

import gov.msa.cert.model.LicenseRecord;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.canonical.CanonicalText;
import gov.msa.cert.time.LicenseDates;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 基于文件系统的证照存储库（演示/批处理用，生产可替换为数据库实现，接口保持不变）。
 *
 * <p>目录结构：
 * <pre>
 *   repo/
 *     record-{certNo}.txt    权威档案
 *     license-{certNo}.txt   已签发电子证照
 * </pre>
 */
public final class LicenseRepository {

    private final Path root;

    public LicenseRepository(Path root) {
        this.root = root;
    }

    public Path root() {
        return root;
    }

    private static String safeCertNo(String certNo) {
        if (!certNo.matches("[A-Za-z0-9._-]+")) {
            throw new IllegalArgumentException("证书编号含非法字符: " + certNo);
        }
        return certNo;
    }

    private Path recordPath(String certNo) {
        return root.resolve("record-" + safeCertNo(certNo) + ".txt");
    }

    private Path licensePath(String certNo) {
        return root.resolve("license-" + safeCertNo(certNo) + ".txt");
    }

    // ---- 权威档案 ----

    public void saveRecord(LicenseRecord record) {
        StringBuilder sb = new StringBuilder();
        sb.append("certNo=").append(record.certNo()).append('\n');
        sb.append("holder=").append(record.holder()).append('\n');
        sb.append("rank=").append(record.rank()).append('\n');
        sb.append("issueDate=").append(LicenseDates.render(record.issueDate())).append('\n');
        sb.append("validityYears=").append(record.validityYears()).append('\n');
        sb.append("issuedAt=").append(LicenseDates.renderInstant(record.issuedAt())).append('\n');
        writeFile(recordPath(record.certNo()), sb.toString());
    }

    public Optional<LicenseRecord> findRecord(String certNo) {
        Path path = recordPath(certNo);
        if (!Files.isRegularFile(path)) {
            return Optional.empty();
        }
        return Optional.of(readRecord(path));
    }

    private LicenseRecord readRecord(Path path) {
        var fields = CanonicalText.parse(readFile(path));
        return new LicenseRecord(
                fields.get("certNo"),
                fields.get("holder"),
                fields.get("rank"),
                LicenseDates.parseDate(fields.get("issueDate")),
                Integer.parseInt(fields.get("validityYears")),
                Instant.parse(fields.get("issuedAt")));
    }

    // ---- 电子证照 ----

    public void saveLicense(SignedLicense license) {
        writeFile(licensePath(license.certNo()), LicenseCodec.serialize(license));
    }

    public Optional<SignedLicense> findLicense(String certNo) {
        Path path = licensePath(certNo);
        if (!Files.isRegularFile(path)) {
            return Optional.empty();
        }
        return Optional.of(LicenseCodec.deserialize(readFile(path)));
    }

    /** 列出所有证照文件对应的证书编号。 */
    public List<String> listCertNos() {
        ensureRoot();
        List<String> result = new ArrayList<>();
        try (Stream<Path> paths = Files.list(root)) {
            paths.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> name.startsWith("license-") && name.endsWith(".txt"))
                    .map(name -> name.substring("license-".length(), name.length() - ".txt".length()))
                    .sorted()
                    .forEach(result::add);
        } catch (IOException e) {
            throw new IllegalStateException("枚举证照目录失败: " + root, e);
        }
        return result;
    }

    private void ensureRoot() {
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new IllegalStateException("创建存储目录失败: " + root, e);
        }
    }

    private void writeFile(Path path, String content) {
        ensureRoot();
        try {
            Files.writeString(path, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("写文件失败: " + path, e);
        }
    }

    private String readFile(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读文件失败: " + path, e);
        }
    }
}
