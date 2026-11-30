# 海事局船员适任证书电子证照签发服务——周年（week-based-year）缺陷修复

## 1. 事故根因

旧证照模板的日期模式使用了大写 `YYYY`：

```java
new DateTimeFormatter.ofPattern("YYYY-MM-dd")   // 错误：YYYY 是 week-based-year（周年）
```

`YYYY` 不是日历年，而是**周年（week-based-year）**。周年的跨年规则取自 JVM 默认
`Locale` 对应的 `WeekFields`，因此同一份代码在不同地区设置的服务器上行为不同：

| 日期 | 日历年（正确） | 周年，zh_CN / en_US（周日起周，minimalDays=1） | 周年，de_DE / en_GB（ISO，周一起周，minimalDays=4） |
|---|---|---|---|
| 2024-12-31（周二） | 2024-12-31 | **2025**-12-31 | **2025**-12-31 |
| 2026-12-31（周四） | 2026-12-31 | **2027**-12-31 | 2026-12-31（当年第 53 周） |
| 2027-01-01（周五） | 2027-01-01 | 2027-01-01 | **2026**-01-01（上年第 53 周） |
| 2023-01-01（周日） | 2023-01-01 | 2023-01-01 | **2022**-01-01（上年第 52 周） |

年底最后几天签发或到期的证照，年份被写成下一年；核验端按签名文本解析，
于是这批证照凭空多出一年有效期。问题平时不可见，只在年初/年末的几天窗口爆发，
且窗口边界随服务器 `Locale` 变化。

## 2. 修复方案

### 2.1 日期生成（签发侧）

- 年份一律使用小写 `yyyy`（year-of-era，日历年），见
  `src/main/java/gov/msa/cert/time/LicenseDates.java`；
- 格式化器固定 `Locale.ROOT`，与服务器地区设置彻底解耦；
- 业务时区固定 `Asia/Shanghai`：`today()`、到期判断都先把瞬时时间转到北京时区再落日期，
  与 JVM 默认时区无关，UTC 16:00（北京次日零点）的跨日边界有专门测试；
- 日期解析做二次校验：SMART 解析器会把 `2026-02-30` 静默归一到 2/28，
  解析后重新渲染比对，不一致即拒绝，杜绝宽松容错；
- 到期日规则集中在一处：`issueDate + N 年 - 1 天`（有效期含到期日当天）。

### 2.2 签名载荷

- 规范化文本（`canonical/CanonicalText.java`）固定字段顺序、固定转义规则，
  签发与核验逐字节复现同一输入；
- `schemaVersion` 参与签名，防止版本降级伪造；
- 签名算法 `SHA256withRSA`，输出标准 Base64。

### 2.3 核验侧（`verify/LicenseVerifier.java`）

核验流水线，前一步失败不给出误导性结论：

1. 文本可解析，否则 `MALFORMED`；
2. 按证照自身字段重建载荷验签，失败 `INVALID_SIGNATURE`；
3. 查权威档案，缺失 `RECORD_NOT_FOUND`（密码学结论单独保留）；
4. 内嵌日期与权威日期不符时，用候选 `Locale` 集合的旧周年渲染器**反查**：
   能解释则 `WEEK_YEAR_BUG_SUSPECT`（绝不放行），不能解释则 `DATE_MISMATCH`；
5. 按北京时区判断到期：`EXPIRED` 或 `VALID`。

**正常证照的核验结论与旧系统完全一致**：日期文本与权威档案一致的证照走相同路径
得到 `VALID`，修复只改变"日期怎么渲染"，不改变正确证照的判定。该约束有
`LicenseVerifierTest` 中的专项用例和 `ReissueServiceTest` 中的"正常证照文件字节不变"
用例守护。

### 2.4 存量重签（`reissue/ReissueService.java`）

- 以**权威档案**为事实来源，不信任证照自带日期；
- 只处置 `WEEK_YEAR_BUG_SUSPECT`，其余证照（含已过期的正常证照）逐张不动；
- 支持 `--dry-run` 只出报告不落盘；
- 幂等：重签后 schema 升级为 v2，再次扫描直接跳过；
- 签名损坏、档案缺失等异常不自动处理，隔离并在报告中列出转人工；
- 重签保留原 `issuedAt`、写入 `reissuedAt`，审计报告逐张记录处置动作。

## 3. 目录结构

```
src/main/java/gov/msa/cert/
  time/       LicenseDates（修复后的唯一日期入口）
              LegacyWeekYearRenderer（旧 YYYY 缺陷复现，仅扫描/测试用）
              WeekYearBugAnalyzer（候选 Locale 反查）
  canonical/  CanonicalText（签名载荷规范化）
  crypto/     RsaSigner、KeyToolSupport
  model/      LicenseRecord（权威档案）、SignedLicense（电子证照）
  store/      LicenseCodec、LicenseRepository（文件存储，接口可换数据库）
  issue/      LicenseIssuer（新签发/重签）、LegacyLicenseIssuer（旧逻辑复现）
  verify/     LicenseVerifier、VerificationResult、VerificationStatus
  reissue/    ReissueService、ReissueReport、ReissueOutcome
  cli/        ReissueCli（批处理入口）
  demo/       DemoMain（端到端演示）
src/test/     65 个零依赖测试用例（自带极简运行器，无需 JUnit）
```

## 4. 构建与运行

零第三方依赖，JDK 17+ 即可，完全离线可构建。

```bash
# 方式一：手工脚本（自动探测 Homebrew JDK）
./build.sh

# 方式二：Gradle
JAVA_HOME=$(/usr/libexec/java_home 2>/dev/null || echo /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home) \
  gradle testHarness --offline

# 端到端演示：复现缺陷 → 核验拦截 → dry-run → 正式重签 → 防篡改 → 时区边界
java -cp build/classes/main gov.msa.cert.demo.DemoMain

# 生产批处理（密码走环境变量，不进进程参数）
export MSA_KEYSTORE_PASSWORD='********'
java -cp build/classes/main gov.msa.cert.cli.ReissueCli \
  --repo /data/msa/licenses --keystore /etc/msa/sign.p12 --alias msa-sign --dry-run
```

## 5. 关键测试（共 65 个用例）

- `LocaleIndependenceTest`：2000–2031 全量日期 × 10 个 Locale，修复后渲染零分歧；
  5 个默认时区下北京日期判断一致；
- `WeekYearBugAnalyzerTest`：JDK 21 实测的周年窗口（含 zh_CN 四天窗口、ISO 年初三天窗口）；
- `LicenseVerifierTest`：正常证照 `VALID` 不变、污染证照 `WEEK_YEAR_BUG_SUSPECT`、
  篡改 `INVALID_SIGNATURE`、到期日当天有效；
- `ReissueServiceTest`：dry-run 不落盘、正常证照字节不变、幂等、隔离与审计报告。
