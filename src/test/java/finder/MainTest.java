package finder;

import finder.JavaSourceFinder.AnalysisOutput;
import finder.config.FinderConfig;
import finder.json.JsonSerializer;
import finder.model.CallNode;
import finder.model.CallTreeResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public final class MainTest {

    public static void main(String[] args) throws Exception {
        testRuntimeIsJdk17();
        testIniParsingAndErrorHandling();
        testWindowsPathHandlingAndSymlinkSourceRoot();
        testMultiSourceRootAndMultiBasePackage();
        testUncompiledSourcesFullScenario();
        testOverloadSelectionAndAmbiguity();
        testSimpleClassNameAmbiguityAndFqn();
        testRecursionAndMutualRecursion();
        testMaxDepthTruncation();
        testJsonEscapingAndFileOutput();
        testSampleSettingsSelfAnalysis();
        System.out.println("All tests passed.");
    }

    private static void testRuntimeIsJdk17() {
        int featureVersion = Runtime.version().feature();
        assert featureVersion == 17 : "Expected JDK 17 runtime, got JDK " + featureVersion;
    }

    private static void testIniParsingAndErrorHandling() throws IOException {
        Path tempDir = Files.createTempDirectory("jsf-test-ini-");
        try {
            Path srcDir = tempDir.resolve("src");
            Files.createDirectories(srcDir);

            // 1. Missing settings.ini should guide user to settings.ini.sample
            boolean missingThrew = false;
            try {
                FinderConfig.loadFromFile(tempDir.resolve("missing.ini"));
            } catch (IllegalArgumentException e) {
                missingThrew = true;
                assert e.getMessage().contains("settings.ini.sample") : "Unexpected msg: " + e.getMessage();
            }
            assert missingThrew : "Expected error when settings.ini does not exist";

            // 2. BOM + comments (# and ;) + section + quoted values + relative paths + method#2 shorthand
            Path iniPath = tempDir.resolve("settings.ini");
            String iniContent = "\uFEFF" + """
                    # Leading comment
                    ; Semicolon comment
                    [finder]
                    source.root = "src"
                    base.package = 'com.example'
                    start.class = Sample
                    start.method = execute#2
                    output.file = out/result.json
                    max.depth = 15
                    """;
            Files.writeString(iniPath, iniContent, StandardCharsets.UTF_8);

            FinderConfig cfg = FinderConfig.loadFromFile(iniPath);
            assert cfg.sourceRoot().equals(srcDir.toAbsolutePath().normalize());
            assert cfg.basePackage().equals("com.example");
            assert cfg.startClass().equals("Sample");
            assert cfg.startMethod().equals("execute");
            assert Integer.valueOf(2).equals(cfg.overloadIndex());
            assert cfg.outputPath().equals(tempDir.resolve("out/result.json").toAbsolutePath().normalize());
            assert cfg.maxDepth() == 15;

            // 3. Unknown key should fail cleanly
            Path badIni = tempDir.resolve("bad.ini");
            Files.writeString(badIni, "unknown.key = 123\n", StandardCharsets.UTF_8);
            boolean unknownThrew = false;
            try {
                FinderConfig.loadFromFile(badIni);
            } catch (IllegalArgumentException e) {
                unknownThrew = true;
                assert e.getMessage().contains("unknown.key");
            }
            assert unknownThrew : "Expected error for unknown INI key";
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testWindowsPathHandlingAndSymlinkSourceRoot() throws IOException {
        Path tempDir = Files.createTempDirectory("jsf-test-winpath-");
        try {
            Path realSrcDir = tempDir.resolve("src/nested");
            writeSource(realSrcDir, "com/win/Demo.java", """
                    package com.win;
                    public class Demo {
                        public void entry() { helper(); }
                        private void helper() {}
                    }
                    """);

            // 1. Windows-style backslash relative paths should work even on macOS/Linux
            Path winRelIni = writeIni(tempDir, """
                    [finder]
                    source.root = src\\nested
                    base.package = com.win
                    start.class = Demo
                    start.method = entry
                    output.file = out\\sub\\result.json
                    """);
            FinderConfig relCfg = FinderConfig.loadFromFile(winRelIni);
            assert relCfg.sourceRoot().equals(realSrcDir.toAbsolutePath().normalize());
            assert relCfg.outputPath().equals(tempDir.resolve("out/sub/result.json").toAbsolutePath().normalize());
            CallTreeResult relTree = new JavaSourceFinder().analyze(relCfg).tree();
            assert relTree.root().filePath().equals("com/win/Demo.java");
            assert findCall(relTree.calls(), "com.win.Demo", "helper") != null;

            // 2. Windows drive absolute path on non-Windows OS should give clear guidance
            if (java.io.File.separatorChar != '\\') {
                Path winAbsIni = tempDir.resolve("win-abs.ini");
                Files.writeString(winAbsIni, """
                        [finder]
                        source.root = C:\\work\\demo\\src\\main\\java
                        base.package = com.win
                        start.class = Demo
                        start.method = entry
                        """, StandardCharsets.UTF_8);
                boolean threwWinDrive = false;
                try {
                    FinderConfig.loadFromFile(winAbsIni);
                } catch (IllegalArgumentException e) {
                    threwWinDrive = true;
                    assert e.getMessage().contains("Windows 전용 경로") : "Unexpected msg: " + e.getMessage();
                }
                assert threwWinDrive : "Expected clear error for Windows drive path on POSIX OS";
            }

            // 3. Symlinked sourceRoot should relativize safely without IllegalArgumentException
            Path linkSrc = tempDir.resolve("src-link");
            try {
                Files.createSymbolicLink(linkSrc, realSrcDir);
                Path symIni = tempDir.resolve("symlink.ini");
                Files.writeString(symIni, """
                        [finder]
                        source.root = src-link
                        base.package = com.win
                        start.class = Demo
                        start.method = entry
                        """, StandardCharsets.UTF_8);
                CallTreeResult symTree = new JavaSourceFinder().analyze(FinderConfig.loadFromFile(symIni)).tree();
                assert symTree.root().filePath().equals("com/win/Demo.java")
                        : "Unexpected symlink relativePath: " + symTree.root().filePath();
            } catch (UnsupportedOperationException | IOException ignored) {
                // Skip symlink sub-check if OS/permissions disallow symlinks
            }
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testMultiSourceRootAndMultiBasePackage() throws IOException {
        Path tempDir = Files.createTempDirectory("jsf-test-multi-");
        try {
            Path projA = tempDir.resolve("proj a/src/main/java");
            Path projB = tempDir.resolve("proj b/src/main/java");

            // Project A: com.alpha.web.CheckoutController -> org.beta.api.PaymentGateway (in Project B!) + SharedUtil (duplicate FQN)
            writeSource(projA, "com/alpha/web/CheckoutController.java", """
                    package com.alpha.web;

                    import com.alpha.common.SharedUtil;
                    import org.beta.api.PaymentGateway;

                    public class CheckoutController {
                        private final PaymentGateway gateway;

                        public CheckoutController(PaymentGateway gateway) {
                            this.gateway = gateway;
                        }

                        public void checkout() {
                            SharedUtil.format();
                            gateway.charge();
                        }
                    }
                    """);

            // Duplicate FQN in Project A (FIRST source.root -> must win!)
            writeSource(projA, "com/alpha/common/SharedUtil.java", """
                    package com.alpha.common;

                    public class SharedUtil {
                        public static void format() {
                            fromProjA();
                        }
                        private static void fromProjA() {}
                    }
                    """);

            // Project B: org.beta.api.PaymentGateway + org.beta.impl.StripeGateway + LedgerClient
            writeSource(projB, "org/beta/api/PaymentGateway.java", """
                    package org.beta.api;

                    public interface PaymentGateway {
                        void charge();
                    }
                    """);

            writeSource(projB, "org/beta/impl/StripeGateway.java", """
                    package org.beta.impl;

                    import org.beta.api.PaymentGateway;

                    public class StripeGateway implements PaymentGateway {
                        private final LedgerClient ledger;

                        public StripeGateway(LedgerClient ledger) {
                            this.ledger = ledger;
                        }

                        @Override
                        public void charge() {
                            ledger.record();
                        }
                    }
                    """);

            writeSource(projB, "org/beta/impl/LedgerClient.java", """
                    package org.beta.impl;

                    public class LedgerClient {
                        public void record() {}
                    }
                    """);

            // Duplicate FQN in Project B (SECOND source.root -> must be ignored with warning!)
            writeSource(projB, "com/alpha/common/SharedUtil.java", """
                    package com.alpha.common;

                    public class SharedUtil {
                        public static void format() {
                            fromProjB();
                        }
                        private static void fromProjB() {}
                    }
                    """);

            // Test quoted paths with spaces + comma-separated source.root and base.package
            Path iniPath = writeIni(tempDir, """
                    [finder]
                    source.root = "proj a/src/main/java", "proj b/src/main/java"
                    base.package = com.alpha, org.beta
                    start.class = CheckoutController
                    start.method = checkout
                    """);

            FinderConfig cfg = FinderConfig.loadFromFile(iniPath);
            assert cfg.sourceRoots().size() == 2 : "Expected 2 sourceRoots, got " + cfg.sourceRoots().size();
            assert cfg.basePackages().size() == 2 : "Expected 2 basePackages, got " + cfg.basePackages().size();

            AnalysisOutput out = new JavaSourceFinder().analyze(cfg);
            CallTreeResult tree = out.tree();

            // 1. Cross-project + cross-package interface dispatch: projA -> projB StripeGateway -> LedgerClient
            CallNode chargeCall = findCall(tree.calls(), "org.beta.impl.StripeGateway", "charge");
            assert chargeCall != null : "Cross-project PaymentGateway.charge should dispatch to org.beta.impl.StripeGateway";
            assert "org.beta.api.PaymentGateway".equals(chargeCall.viaInterface());
            assert findCall(chargeCall.children(), "org.beta.impl.LedgerClient", "record") != null
                    : "Expected LedgerClient.record inside StripeGateway.charge";

            // 2. Duplicate FQN: first source.root (projA) wins + warning emitted
            CallNode formatCall = findCall(tree.calls(), "com.alpha.common.SharedUtil", "format");
            assert formatCall != null : "SharedUtil.format should be tracked";
            assert findCall(formatCall.children(), "com.alpha.common.SharedUtil", "fromProjA") != null
                    : "First source.root (projA) implementation should win on duplicate FQN";
            assert findCall(formatCall.children(), "com.alpha.common.SharedUtil", "fromProjB") == null
                    : "Second source.root (projB) duplicate FQN should be ignored";
            assert out.warnings().stream().anyMatch(w -> w.contains("com.alpha.common.SharedUtil"))
                    : "Expected duplicate FQN warning, got " + out.warnings();

            // 3. Missing second source.root must fail fast with clear error
            Path missingIni = tempDir.resolve("missing-second.ini");
            Files.writeString(missingIni, """
                    [finder]
                    source.root = "proj a/src/main/java", "proj-nonexistent/src/main/java"
                    base.package = com.alpha, org.beta
                    start.class = CheckoutController
                    start.method = checkout
                    """, StandardCharsets.UTF_8);
            boolean threwMissing = false;
            try {
                FinderConfig.loadFromFile(missingIni);
            } catch (IllegalArgumentException e) {
                threwMissing = true;
                assert e.getMessage().contains("proj-nonexistent") : "Unexpected error: " + e.getMessage();
            }
            assert threwMissing : "Expected error when any source.root directory does not exist";
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testUncompiledSourcesFullScenario() throws IOException {
        Path tempRoot = Files.createTempDirectory("jsf-test-full-");
        try {
            Path srcRoot = tempRoot.resolve("src");

            writeSource(srcRoot, "com/demo/controller/OrderController.java", """
                    package com.demo.controller;

                    import com.external.framework.RestController;
                    import com.external.MissingLibrary;
                    import com.demo.model.OrderDto;
                    import com.demo.model.OrderItem;
                    import com.demo.service.OrderService;
                    import com.demo.util.OrderValidator;
                    import java.util.List;
                    import java.util.Optional;

                    @RestController
                    public class OrderController {
                        private final OrderService orderService;
                        private MissingLibrary externalLib;

                        public OrderController(OrderService orderService) {
                            this.orderService = orderService;
                        }

                        public void createOrder(OrderDto dto, List<OrderItem> items, Optional<OrderService> optSvc) {
                            externalLib.ignoredExternalCall();
                            dto.setStatus("NEW");
                            String st = dto.getStatus();
                            dto.getCustomer().verify();

                            var validator = new OrderValidator(st);
                            validator.validate();
                            if (dto.isUrgent()) {
                                orderService.process(dto);
                            } else {
                                orderService.process(dto);
                            }

                            for (var item : items) {
                                item.product().checkStock();
                            }

                            items.forEach(this::auditItem);
                            optSvc.orElseThrow().getOrderReport();
                        }

                        private void auditItem(OrderItem item) {
                            orderService.audit();
                        }
                    }
                    """);

            writeSource(srcRoot, "com/demo/service/OrderService.java", """
                    package com.demo.service;

                    import com.demo.model.OrderDto;

                    public interface OrderService {
                        void process(OrderDto dto);
                        void audit();
                        String getOrderReport();
                    }
                    """);

            writeSource(srcRoot, "com/demo/service/BaseService.java", """
                    package com.demo.service;

                    public abstract class BaseService {
                        protected void logBase() {
                            recordInternal();
                        }

                        private void recordInternal() {
                        }
                    }
                    """);

            writeSource(srcRoot, "com/demo/service/OrderServiceImpl.java", """
                    package com.demo.service;

                    import com.demo.model.OrderDto;
                    import com.demo.repo.OrderRepository;
                    import static com.demo.util.PriceHelper.calculateTax;

                    public class OrderServiceImpl extends BaseService implements OrderService {
                        private final OrderRepository repository;

                        public OrderServiceImpl(OrderRepository repository) {
                            this.repository = repository;
                        }

                        @Override
                        public void process(OrderDto dto) {
                            super.logBase();
                            calculateTax(100);
                            repository.save(dto);
                        }

                        @Override
                        public void audit() {
                            logBase();
                        }

                        @Override
                        public String getOrderReport() {
                            return repository.findAllSummary();
                        }
                    }
                    """);

            writeSource(srcRoot, "com/demo/repo/OrderRepository.java", """
                    package com.demo.repo;

                    import com.demo.model.OrderDto;

                    public interface OrderRepository {
                        void save(OrderDto dto);
                        String findAllSummary();
                    }
                    """);

            writeSource(srcRoot, "com/demo/util/OrderValidator.java", """
                    package com.demo.util;

                    public class OrderValidator {
                        public OrderValidator(String status) {
                            checkNotBlank(status);
                        }

                        public void validate() {
                        }

                        private void checkNotBlank(String s) {
                        }
                    }
                    """);

            writeSource(srcRoot, "com/demo/util/PriceHelper.java", """
                    package com.demo.util;

                    public final class PriceHelper {
                        public static int calculateTax(int amount) {
                            return amount / 10;
                        }
                    }
                    """);

            writeSource(srcRoot, "com/demo/model/OrderDto.java", """
                    package com.demo.model;

                    import lombok.Getter;
                    import lombok.Setter;

                    @Getter
                    @Setter
                    public class OrderDto {
                        private String status;
                        private boolean urgent;
                        private Customer customer;

                        public String getStatus() {
                            return this.status;
                        }

                        public void setStatus(String status) {
                            this.status = status;
                        }

                        public boolean isUrgent() {
                            return urgent;
                        }
                    }
                    """);

            writeSource(srcRoot, "com/demo/model/Customer.java", """
                    package com.demo.model;

                    public class Customer {
                        public void verify() {
                        }
                    }
                    """);

            writeSource(srcRoot, "com/demo/model/Product.java", """
                    package com.demo.model;

                    public class Product {
                        public void checkStock() {
                        }
                    }
                    """);

            writeSource(srcRoot, "com/demo/model/OrderItem.java", """
                    package com.demo.model;

                    public record OrderItem(Product product, int quantity) {
                    }
                    """);

            writeSource(srcRoot, "com/demoextra/Outside.java", """
                    package com.demoextra;

                    public class Outside {
                        public void nope() {}
                    }
                    """);

            Path iniPath = writeIni(tempRoot, """
                    [finder]
                    source.root = src
                    base.package = com.demo
                    start.class = OrderController
                    start.method = createOrder
                    """);

            FinderConfig config = FinderConfig.loadFromFile(iniPath);
            JavaSourceFinder finder = new JavaSourceFinder();
            AnalysisOutput output = finder.analyze(config);
            CallTreeResult tree = output.tree();

            assert tree.root().className().equals("com.demo.controller.OrderController");
            assert tree.root().methodName().equals("createOrder");

            // 1. Getter/Setter excluded
            assert findCall(tree.calls(), "com.demo.model.OrderDto", "getStatus") == null : "getStatus should be excluded";
            assert findCall(tree.calls(), "com.demo.model.OrderDto", "setStatus") == null : "setStatus should be excluded";
            assert findCall(tree.calls(), "com.demo.model.OrderDto", "isUrgent") == null : "isUrgent should be excluded";
            assert findCall(tree.calls(), "com.demo.model.OrderDto", "getCustomer") == null : "Lombok getCustomer should be excluded";
            assert findCall(tree.calls(), "com.demo.model.OrderItem", "product") == null : "Record accessor product() should be excluded";

            // 2. Chained call through Lombok getter -> Customer.verify()
            CallNode customerVerify = findCall(tree.calls(), "com.demo.model.Customer", "verify");
            assert customerVerify != null : "Chained Customer.verify() via Lombok getter should be tracked";

            // 3. Constructor (<init>) MUST be excluded, while method call on var local variable is still tracked!
            CallNode validatorCtor = findCall(tree.calls(), "com.demo.util.OrderValidator", "<init>");
            assert validatorCtor == null : "Constructor OrderValidator.<init> should be excluded";
            assert findCall(tree.calls(), "com.demo.util.OrderValidator", "validate") != null
                    : "Method call on var local variable initialized via new should still be tracked";
            assertNoInitTargets(tree.calls());

            // 4. Interface dispatch -> OrderServiceImpl.process (2 lines)
            CallNode processCall = findCall(tree.calls(), "com.demo.service.OrderServiceImpl", "process");
            assert processCall != null : "Interface OrderService.process should dispatch to OrderServiceImpl";
            assert "com.demo.service.OrderService".equals(processCall.viaInterface());
            assert processCall.callMethodLines().size() == 2;

            CallNode logBaseCall = findCall(processCall.children(), "com.demo.service.BaseService", "logBase");
            assert logBaseCall != null;
            assert findCall(logBaseCall.children(), "com.demo.service.BaseService", "recordInternal") != null;
            assert findCall(processCall.children(), "com.demo.util.PriceHelper", "calculateTax") != null;
            assert findCall(processCall.children(), "com.demo.repo.OrderRepository", "save") != null;

            // 5. Enhanced-for var + record accessor chaining -> Product.checkStock()
            assert findCall(tree.calls(), "com.demo.model.Product", "checkStock") != null;

            // 6. Method reference this::auditItem -> OrderServiceImpl.audit
            CallNode auditItem = findCall(tree.calls(), "com.demo.controller.OrderController", "auditItem");
            assert auditItem != null;
            assert findCall(auditItem.children(), "com.demo.service.OrderServiceImpl", "audit") != null;

            // 7. Non-trivial getOrderReport() via Optional<OrderService>.orElseThrow()
            CallNode reportCall = findCall(tree.calls(), "com.demo.service.OrderServiceImpl", "getOrderReport");
            assert reportCall != null;
            assert findCall(reportCall.children(), "com.demo.repo.OrderRepository", "findAllSummary") != null;

            String json = JsonSerializer.toJson(tree);
            assert json.contains("\"fromClass\": \"com.demo.controller.OrderController\"");
            assert json.contains("\"toClass\": \"com.demo.service.OrderServiceImpl\"");
            assert json.contains("\"callMethodLines\": [");
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    private static void testOverloadSelectionAndAmbiguity() throws IOException {
        Path tempRoot = Files.createTempDirectory("jsf-test-overload-");
        try {
            Path srcRoot = tempRoot.resolve("src");
            writeSource(srcRoot, "com/ov/Worker.java", """
                    package com.ov;

                    public class Worker {
                        public void work(String s) {
                            firstHelper();
                        }

                        public void work(int n) {
                            secondHelper();
                        }

                        public void work(String s, int n) {
                            thirdHelper();
                        }

                        private void firstHelper() {}
                        private void secondHelper() {}
                        private void thirdHelper() {}
                    }
                    """);

            JavaSourceFinder finder = new JavaSourceFinder();

            // 1. Omitting overload index must fail with 1..3 guidance mentioning settings.ini
            Path iniAmbig = writeIni(tempRoot, """
                    source.root = src
                    base.package = com.ov
                    start.class = Worker
                    start.method = work
                    """);
            boolean threw = false;
            try {
                finder.analyze(FinderConfig.loadFromFile(iniAmbig));
            } catch (IllegalArgumentException e) {
                threw = true;
                String msg = e.getMessage();
                assert msg.contains("overload.index") : "Expected settings.ini guidance: " + msg;
                assert msg.contains("1. work(String)");
                assert msg.contains("2. work(int)");
                assert msg.contains("3. work(String, int)");
            }
            assert threw : "Expected ambiguity error for overloaded start method";

            // 2. Select #2 via overload.index = 2
            Path ini2 = writeIni(tempRoot, """
                    source.root = src
                    base.package = com.ov
                    start.class = Worker
                    start.method = work
                    overload.index = 2
                    """);
            CallTreeResult r2 = finder.analyze(FinderConfig.loadFromFile(ini2)).tree();
            assert r2.root().overloadIndex() == 2;
            assert r2.root().signature().equals("work(int)");
            assert findCall(r2.calls(), "com.ov.Worker", "secondHelper") != null;
            assert findCall(r2.calls(), "com.ov.Worker", "firstHelper") == null;

            // 3. Select #3 via start.method = work#3
            Path ini3 = writeIni(tempRoot, """
                    source.root = src
                    base.package = com.ov
                    start.class = Worker
                    start.method = work#3
                    """);
            CallTreeResult r3 = finder.analyze(FinderConfig.loadFromFile(ini3)).tree();
            assert r3.root().overloadIndex() == 3;
            assert findCall(r3.calls(), "com.ov.Worker", "thirdHelper") != null;
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    private static void testSimpleClassNameAmbiguityAndFqn() throws IOException {
        Path tempRoot = Files.createTempDirectory("jsf-test-ambig-");
        try {
            Path srcRoot = tempRoot.resolve("src");
            writeSource(srcRoot, "com/dup/a/Helper.java", """
                    package com.dup.a;
                    public class Helper {
                        public void run() { alpha(); }
                        private void alpha() {}
                    }
                    """);
            writeSource(srcRoot, "com/dup/b/Helper.java", """
                    package com.dup.b;
                    public class Helper {
                        public void run() { beta(); }
                        private void beta() {}
                    }
                    """);

            JavaSourceFinder finder = new JavaSourceFinder();

            Path iniAmbig = writeIni(tempRoot, """
                    source.root = src
                    base.package = com.dup
                    start.class = Helper
                    start.method = run
                    """);
            boolean threw = false;
            try {
                finder.analyze(FinderConfig.loadFromFile(iniAmbig));
            } catch (IllegalArgumentException e) {
                threw = true;
                assert e.getMessage().contains("com.dup.a.Helper");
                assert e.getMessage().contains("com.dup.b.Helper");
            }
            assert threw : "Expected ambiguity error for duplicate simple class names";

            Path iniFqn = writeIni(tempRoot, """
                    source.root = src
                    base.package = com.dup
                    start.class = com.dup.b.Helper
                    start.method = run
                    """);
            CallTreeResult r = finder.analyze(FinderConfig.loadFromFile(iniFqn)).tree();
            assert findCall(r.calls(), "com.dup.b.Helper", "beta") != null;
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    private static void testRecursionAndMutualRecursion() throws IOException {
        Path tempRoot = Files.createTempDirectory("jsf-test-rec-");
        try {
            Path srcRoot = tempRoot.resolve("src");
            writeSource(srcRoot, "com/rec/NodeA.java", """
                    package com.rec;
                    public class NodeA {
                        private NodeB b;
                        public void ping() {
                            ping();
                            b.pong();
                        }
                    }
                    """);
            writeSource(srcRoot, "com/rec/NodeB.java", """
                    package com.rec;
                    public class NodeB {
                        private NodeA a;
                        public void pong() {
                            a.ping();
                        }
                    }
                    """);

            Path iniPath = writeIni(tempRoot, """
                    source.root = src
                    base.package = com.rec
                    start.class = NodeA
                    start.method = ping
                    """);

            JavaSourceFinder finder = new JavaSourceFinder();
            CallTreeResult r = finder.analyze(FinderConfig.loadFromFile(iniPath)).tree();

            CallNode directSelf = findCall(r.calls(), "com.rec.NodeA", "ping");
            assert directSelf != null && directSelf.recursive() && directSelf.children().isEmpty();

            CallNode toB = findCall(r.calls(), "com.rec.NodeB", "pong");
            assert toB != null && !toB.recursive();
            CallNode backToA = findCall(toB.children(), "com.rec.NodeA", "ping");
            assert backToA != null && backToA.recursive() && backToA.children().isEmpty();
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    private static void testMaxDepthTruncation() throws IOException {
        Path tempRoot = Files.createTempDirectory("jsf-test-depth-");
        try {
            Path srcRoot = tempRoot.resolve("src");
            writeSource(srcRoot, "com/depth/Chain.java", """
                    package com.depth;
                    public class Chain {
                        public void m1() { m2(); }
                        public void m2() { m3(); }
                        public void m3() { m4(); }
                        public void m4() {}
                    }
                    """);

            Path iniPath = writeIni(tempRoot, """
                    source.root = src
                    base.package = com.depth
                    start.class = Chain
                    start.method = m1
                    max.depth = 2
                    """);

            JavaSourceFinder finder = new JavaSourceFinder();
            CallTreeResult r = finder.analyze(FinderConfig.loadFromFile(iniPath)).tree();

            CallNode m2 = findCall(r.calls(), "com.depth.Chain", "m2");
            assert m2 != null && !m2.truncated();
            CallNode m3 = findCall(m2.children(), "com.depth.Chain", "m3");
            assert m3 != null && m3.truncated() && m3.children().isEmpty();
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    private static void testJsonEscapingAndFileOutput() throws IOException {
        assert JsonSerializer.escape("a\"b\\c\nd\te").equals("a\\\"b\\\\c\\nd\\te");

        Path tempRoot = Files.createTempDirectory("jsf-test-out-");
        try {
            Path srcRoot = tempRoot.resolve("src");
            writeSource(srcRoot, "com/cli/App.java", """
                    package com.cli;
                    public class App {
                        public void start() { run(); }
                        private void run() {}
                    }
                    """);

            Path iniPath = writeIni(tempRoot, """
                    [finder]
                    source.root = src
                    base.package = com.cli
                    start.class = App
                    start.method = start
                    output.file = out/result.json
                    """);

            int code = Main.run(iniPath);
            assert code == 0 : "Main.run returned non-zero: " + code;

            Path outFile = tempRoot.resolve("out/result.json");
            assert Files.exists(outFile) : "Output JSON file was not created";
            String content = Files.readString(outFile, StandardCharsets.UTF_8);
            assert content.contains("\"toMethod\": \"run\"");
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    private static void testSampleSettingsSelfAnalysis() throws IOException {
        Path selfSrcRoot = Path.of("src/main/java").toAbsolutePath().normalize();
        if (!Files.exists(selfSrcRoot)) {
            return;
        }
        Path tempDir = Files.createTempDirectory("jsf-test-self-");
        try {
            Path iniPath = writeIni(tempDir, """
                    [finder]
                    source.root = %s
                    base.package = finder
                    start.class = Main
                    start.method = main
                    """.formatted(selfSrcRoot.toString()));
            FinderConfig cfg = FinderConfig.loadFromFile(iniPath);
            JavaSourceFinder finder = new JavaSourceFinder();
            CallTreeResult r = finder.analyze(cfg).tree();

            assert r.root().className().equals("finder.Main");
            assert r.root().methodName().equals("main");
            CallNode runNoArg = findCall(r.calls(), "finder.Main", "run");
            assert runNoArg != null : "Main.main should call Main.run()";
            CallNode runWithPath = findCall(runNoArg.children(), "finder.Main", "run");
            assert runWithPath != null : "Main.run() should call Main.run(Path)";
            assert findCall(runWithPath.children(), "finder.config.FinderConfig", "loadFromFile") != null;
            assert findCall(runWithPath.children(), "finder.JavaSourceFinder", "analyze") != null;
            assert findCall(runWithPath.children(), "finder.json.JsonSerializer", "toJson") != null;
            assertNoInitTargets(r.calls());
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void assertNoInitTargets(List<CallNode> nodes) {
        for (CallNode n : nodes) {
            assert !"<init>".equals(n.toMethod())
                    : "Found forbidden <init> target: " + n.fromClass() + "." + n.fromMethod() + " -> " + n.toClass();
            assertNoInitTargets(n.children());
        }
    }

    private static Path writeIni(Path dir, String content) throws IOException {
        Path iniPath = dir.resolve("settings.ini");
        Files.writeString(iniPath, content, StandardCharsets.UTF_8);
        return iniPath;
    }

    private static CallNode findCall(List<CallNode> nodes, String toClass, String toMethod) {
        for (CallNode n : nodes) {
            if (n.toClass().equals(toClass) && n.toMethod().equals(toMethod)) {
                return n;
            }
        }
        return null;
    }

    private static void writeSource(Path root, String relativePath, String content) throws IOException {
        Path file = root.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        }
    }
}
