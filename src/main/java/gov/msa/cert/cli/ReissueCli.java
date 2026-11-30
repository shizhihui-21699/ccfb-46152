package gov.msa.cert.cli;

import gov.msa.cert.crypto.KeyToolSupport;
import gov.msa.cert.crypto.RsaSigner;
import gov.msa.cert.issue.LicenseIssuer;
import gov.msa.cert.reissue.ReissueReport;
import gov.msa.cert.reissue.ReissueService;
import gov.msa.cert.store.LicenseRepository;
import gov.msa.cert.time.WeekYearBugAnalyzer;
import gov.msa.cert.verify.LicenseVerifier;

import java.nio.file.Path;
import java.time.Clock;

/**
 * 存量重签命令行入口。
 *
 * <pre>
 * 用法:
 *   reissue --repo <目录> --keystore <p12文件> --alias <别名> [--dry-run]
 * 密码通过环境变量 MSA_KEYSTORE_PASSWORD 传入，避免出现在命令行参数/进程列表里。
 * </pre>
 */
public final class ReissueCli {

    public static final String PASSWORD_ENV = "MSA_KEYSTORE_PASSWORD";

    private ReissueCli() {
    }

    public static void main(String[] args) {
        try {
            Arguments parsed = Arguments.parse(args);
            String password = System.getenv(PASSWORD_ENV);
            if (password == null || password.isEmpty()) {
                throw new IllegalArgumentException(
                        "未设置环境变量 " + PASSWORD_ENV + "，无法读取 KeyStore 密码");
            }

            RsaSigner signer = KeyToolSupport.loadFromKeystore(
                    parsed.keystore, password.toCharArray(), parsed.alias);

            LicenseRepository repository = new LicenseRepository(parsed.repo);
            WeekYearBugAnalyzer analyzer = WeekYearBugAnalyzer.withDefaults();
            Clock clock = Clock.systemUTC();
            LicenseVerifier verifier = new LicenseVerifier(signer, analyzer, clock);
            LicenseIssuer issuer = new LicenseIssuer(signer);
            ReissueService service = new ReissueService(repository, verifier, issuer, clock);

            ReissueReport report = service.scanAndReissue(parsed.dryRun);
            System.out.println(report.render());

            // 有隔离项时以非零码退出，便于调度系统发现并告警
            if (report.quarantinedCount() > 0) {
                System.exit(2);
            }
        } catch (Exception e) {
            System.err.println("重签任务失败: " + e.getMessage());
            System.exit(1);
        }
    }

    private record Arguments(Path repo, Path keystore, String alias, boolean dryRun) {

        static Arguments parse(String[] args) {
            Path repo = null;
            Path keystore = null;
            String alias = null;
            boolean dryRun = false;

            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--repo" -> repo = Path.of(requireValue(args, ++i, "--repo"));
                    case "--keystore" -> keystore = Path.of(requireValue(args, ++i, "--keystore"));
                    case "--alias" -> alias = requireValue(args, ++i, "--alias");
                    case "--dry-run" -> dryRun = true;
                    default -> throw new IllegalArgumentException("未知参数: " + args[i]);
                }
            }
            if (repo == null || keystore == null || alias == null) {
                throw new IllegalArgumentException(
                        "用法: reissue --repo <目录> --keystore <p12文件> --alias <别名> [--dry-run]");
            }
            return new Arguments(repo, keystore, alias, dryRun);
        }

        private static String requireValue(String[] args, int index, String flag) {
            if (index >= args.length) {
                throw new IllegalArgumentException("参数 " + flag + " 缺少取值");
            }
            return args[index];
        }
    }
}
