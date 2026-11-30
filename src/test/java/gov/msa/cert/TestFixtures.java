package gov.msa.cert;

import gov.msa.cert.crypto.KeyToolSupport;
import gov.msa.cert.crypto.RsaSigner;
import gov.msa.cert.model.LicenseRecord;

import java.time.Instant;
import java.time.LocalDate;

/** 测试共享夹具。 */
public final class TestFixtures {

    private TestFixtures() {
    }

    public static RsaSigner newSigner() {
        return KeyToolSupport.generateDemoKeyPair();
    }

    public static LicenseRecord record(String certNo, LocalDate issueDate, int years) {
        return new LicenseRecord(certNo, "张伟", "船长", issueDate, years,
                Instant.parse("2026-12-31T01:00:00Z"));
    }

    /** 落在 ISO 周年事故窗口内的权威记录。 */
    public static LicenseRecord yearEndRecord() {
        return record("MSA20261231001", LocalDate.of(2026, 12, 31), 5);
    }

    /** 年中普通记录，任何 Locale 下都不会触发周年分歧。 */
    public static LicenseRecord midYearRecord() {
        return record("MSA20260701004", LocalDate.of(2026, 7, 1), 2);
    }
}
