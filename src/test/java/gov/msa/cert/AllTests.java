package gov.msa.cert;

import gov.msa.cert.canonical.CanonicalTextTest;
import gov.msa.cert.crypto.RsaSignerTest;
import gov.msa.cert.issue.IssuerTest;
import gov.msa.cert.reissue.ReissueServiceTest;
import gov.msa.cert.time.LocaleIndependenceTest;
import gov.msa.cert.time.LicenseDatesTest;
import gov.msa.cert.time.WeekYearBugAnalyzerTest;
import gov.msa.cert.verify.LicenseVerifierTest;

import java.util.List;

/**
 * 全部内置测试的统一入口（build.gradle 的 testHarness 任务调用本类）。
 */
public final class AllTests {

    private AllTests() {
    }

    public static void main(String[] args) {
        List<TestCase> suites = List.of(
                new LicenseDatesTest(),
                new WeekYearBugAnalyzerTest(),
                new LocaleIndependenceTest(),
                new CanonicalTextTest(),
                new RsaSignerTest(),
                new IssuerTest(),
                new LicenseVerifierTest(),
                new ReissueServiceTest());

        int totalFailures = 0;
        int totalCases = 0;
        for (TestCase suite : suites) {
            totalFailures += suite.run();
        }
        System.out.println();
        if (totalFailures == 0) {
            System.out.println("ALL TESTS PASSED");
            System.exit(0);
        } else {
            System.out.println(totalFailures + " TEST(S) FAILED");
            System.exit(1);
        }
    }
}
