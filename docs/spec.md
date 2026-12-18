# java-source-finder 구현 명세서 (Specification)

> 최종 갱신일: 2026-12-17  
> 기준 요구사항: `todo.md` 및 설계 확정 사항

---

## 1. 프로젝트 개요

`java-source-finder`는 **컴파일되지 않은 Java 소스 코드**와 프로젝트 루트의 **`settings.ini` 설정 파일**을 입력으로 받아, 지정된 출발점(클래스명, 메소드명)에서 시작하는 메소드 호출 관계를 정적으로 추적하여 **계층 구조화된 JSON**으로 출력하는 순수 JDK 17 애플리케이션입니다.

### 핵심 목표 및 제약 조건
- **런타임/컴파일러**: JDK 17 (`--release 17`, 바이트코드 major version 61)
- **외부 라이브러리 미사용**: 서드파티 JAR 및 외부 빌드 도구(Gradle/Maven) 없이 JDK 17 표준 모듈(`java.base`, `java.compiler`, `jdk.compiler`)과 `make`만으로 빌드·실행·테스트
- **미컴파일 소스 지원**: 외부 라이브러리 import가 누락되었거나 컴파일이 불가능한 Java 프로젝트도 AST 파싱을 통해 분석
- **제어 흐름 무시**: 조건문(`if`/`switch`), 반복문(`for`/`while`) 등의 분기 조건을 평가하지 않고 메소드 본문 내 호출 구문을 정적으로 수집
- **시각화 연계**: 출력 JSON을 향후 HTML Canvas 기반 호출 관계 시각화 웹페이지의 입력 데이터로 활용

---

## 2. 개발 환경 및 빌드 구성

### 2.1 프로젝트 설정 파일
- `Makefile`: macOS 환경에서 `/usr/libexec/java_home -v 17`을 우선 탐지하여 시스템 기본 Java 버전과 무관하게 JDK 17로 컴파일·실행·패키징 수행 (`JAVA_HOME` 폴백 지원)
  - 컴파일 옵션: `javac --release 17 -encoding UTF-8 -Xlint:all -Werror`
  - 타깃: `make check-jdk`, `make build`, `make run`, `make test`, `make jar`, `make minify-html`, `make clean`
- `settings.ini.sample`: 프로젝트 루트 설정 파일 템플릿 (git 추적 대상)
- `settings.ini`: 프로젝트 루트 로컬 실행 설정 파일 (`.gitignore` 제외 대상)
- `.java-version`: `17`
- `.editorconfig`: UTF-8, LF, Java 4-space / JSON·MD 2-space / Makefile tab 규칙
- `.gitignore`: `build/`, `out/`, `*.class`, `*.jar`, `settings.ini`, OS/IDE 임시 파일 제외
- `.vscode/settings.json`, `.vscode/launch.json`: JavaSE-17 런타임, `src/main/java`·`src/test/java` 소스 경로, `Main` / `MainTest` 실행 구성

### 2.2 테스트 방식
- JUnit 등 외부 프레임워크 대신 Java 기본 `assert`(`java -ea`)를 사용한 자체 실행 테스트 스위트(`finder.MainTest`)

---

## 3. 아키텍처 및 패키지 구성

### 3.1 처리 파이프라인

```text
settings.ini (FinderConfig)
  -> [1] JavaSourceParser   : jdk.compiler JavacTask.parse()로 대상 패키지 .java 파일 AST 파싱
  -> [2] ProjectIndexer     : 클래스/인터페이스/상속/필드/메소드(1..n)/import 심볼 테이블(ProjectIndex) 구축
  -> [3] CallTreeBuilder    : 출발 메소드부터 DFS 탐색, TypeResolver로 수신자 타입·오버로드·다형성 해석
  -> [4] JsonSerializer     : 계층 트리(CallTreeResult)를 RFC 8259 호환 JSON 문자열로 직렬화
  -> stdout 또는 output.file 파일 출력
```

### 3.2 소스 파일 목록 및 역할

| 패키지 / 파일 | 역할 |
|---|---|
| `settings.ini.sample` | 프로젝트 루트 설정 파일 샘플 템플릿 |
| `src/main/java/finder/Main.java` | 애플리케이션 진입점, 프로젝트 루트 `settings.ini` 로드, 종료 코드 제어(`0`: 성공, `1`: 설정·해석 오류, `2`: I/O·예기치 않은 오류), stdout/파일 출력 |
| `src/main/java/finder/JavaSourceFinder.java` | 파싱 -> 인덱싱 -> 시작점 해석 -> 호출 트리 생성을 오케스트레이션하는 파사드 |
| `src/main/java/finder/config/FinderConfig.java` | `settings.ini` INI 파서(UTF-8/BOM, `[section]`, `#`/`;` 주석, 따옴표, 상대 경로 해석) 및 유효성 검증 (`start.method = name#n` 축약 지원) |
| `src/main/java/finder/parser/JavaSourceParser.java` | `ToolProvider.getSystemJavaCompiler()` + `JavacTask.parse()` 기반 AST 파서, 패키지 필터링 및 구문 오류 진단 수집 |
| `src/main/java/finder/index/ProjectIndexer.java` | 2-Pass 인덱서: (1) 클래스/필드/메소드/레코드/Lombok 어노테이션/임포트 추출 및 Getter·Setter 판별, (2) 상속(`extends`) 및 구현(`implements`) 역인덱스 구축 |
| `src/main/java/finder/index/ProjectIndex.java` | 심볼 조회, 출발 클래스(단순명/FQN) 및 출발 메소드(오버로드 `1..n`) 해석, 계층 구조(상위/하위 타입, 필드) 탐색 |
| `src/main/java/finder/resolver/TypeResolver.java` | 렉시컬 `Scope` 관리, 표현식 타입 추론, 패키지 간 `TypeRef` 정규화(`qualifyTypeRef`), 오버로드 매칭, 인터페이스·추상 클래스 다형성 디스패치 |
| `src/main/java/finder/analyzer/CallTreeBuilder.java` | `TreeScanner` 기반 메소드 본문 순회, 호출 라인 번호 집계, 직접/상호 재귀 차단 및 `maxDepth` 제어 |
| `src/main/java/finder/json/JsonSerializer.java` | 외부 의존성 없는 2-space pretty-print JSON 직렬화 및 특수문자/제어문자 이스케이프 |
| `src/main/java/finder/model/TypeRef.java` | 원시 타입명, 제네릭 타입 인자, 배열 차원을 표현하는 AST 타입 참조 모델 |
| `src/main/java/finder/model/ParamInfo.java` | 메소드 파라미터명, 타입, 가변인자(`...`) 여부 모델 |
| `src/main/java/finder/model/FieldInfo.java` | 멤버 필드명, 타입, `static` 여부 모델 |
| `src/main/java/finder/model/MethodKey.java` | `(className, methodName, declarationOrder)` 기반 메소드 고유 식별 키 |
| `src/main/java/finder/model/MethodInfo.java` | 메소드 메타데이터, 시그니처, arity 매칭, `trivialAccessor` 여부, AST 노드 및 `SourcePositions` 보유 |
| `src/main/java/finder/model/ClassInfo.java` | 클래스/인터페이스/enum/record/중첩 클래스 메타데이터, import 목록, 상속/구현 관계, 필드/메소드/레코드 컴포넌트 보유 |
| `src/main/java/finder/model/CallNode.java` | 호출 엣지 및 하위 호출 목록(`children`)을 표현하는 트리 노드 모델 |
| `src/main/java/finder/model/CallTreeResult.java` | 최상위 루트 정보(`RootInfo`)와 호출 목록(`calls`)을 담는 최종 결과 모델 |
| `src/test/java/finder/MainTest.java` | 통합 및 단위 테스트 스위트 |

---

## 4. 상세 기능 명세

### 4.1 설정 파일 (`settings.ini`) 인터페이스

CLI 인자 입력을 사용하지 않고 프로젝트 루트의 `settings.ini` 파일을 읽어 동작합니다. 파일이 존재하지 않으면 `settings.ini.sample`을 복사해 생성하도록 안내하고 종료 코드 `1`로 종료합니다.

| 키 | 필수 | 기본값 | 설명 |
|---|---|---|---|
| `source.root` | 예 | - | Java 소스 루트 디렉터리 경로 — 컴마(`,`)로 여러 프로젝트 경로 입력 가능 (공백 포함 경로는 항목별 따옴표 지원, 상대 경로는 `settings.ini` 기준) |
| `base.package` | 예 | - | 탐색 대상 패키지명 — 컴마(`,`)로 여러 패키지 입력 가능 (각 패키지 및 하위 패키지 포함) |
| `start.class` | 예 | - | 출발 클래스명 (단순명 또는 FQN, 중첩 클래스 `Outer.Inner` 지원) |
| `start.method` | 예 | - | 출발 메소드명 (`name` 또는 `name#번호`, 생성자는 `<init>` 또는 클래스 단순명) |
| `overload.index` | 아니오 | 미지정 | 클래스 내 선언 순서 기준 오버로드 번호 (`1..n`) |
| `output.file` | 아니오 | 미지정 | JSON 결과 저장 경로 (비어 있으면 표준 출력 `stdout`, 상대 경로는 `settings.ini` 기준, 상위 디렉터리 자동 생성) |
| `max.depth` | 아니오 | `50` | 최대 탐색 깊이 (`0` 이하이면 무제한) |

- **INI 파싱 및 경로 처리 규칙**:
  - UTF-8 (BOM 자동 제거), `[section]` 헤더 허용, 줄 맨 앞 `#` 또는 `;` 주석 무시(값 내부 `#`는 `process#2` 지원을 위해 보존), 값 양끝 `"`/`'` 따옴표 자동 제거, 미등록 키 감지 시 라인 번호와 함께 오류 반환.
  - 크로스플랫폼 경로 처리: Windows에서는 `C:\...` 단일 백슬래시·`/` 혼용·상대 경로 모두 지원하며, macOS/Linux에서도 `src\main\java` 같은 `\` 상대 경로를 `/`로 자동 정규화하고 Windows 전용 드라이브/UNC 절대 경로 입력 시 명확한 안내 오류를 반환.
  - `JavaSourceParser`는 `toRealPath()` 정규화 및 안전 `relativize()` 폴백으로 Windows Junction·심볼릭 링크·드라이브 대소문자 차이를 방어.
- **Windows 실행 스크립트**: `scripts/build.bat` (컴파일 및 JAR 패키징, `@argfile` 슬래시 정규화로 긴 경로·공백 경로 안전 처리), `scripts/run.bat` (UTF-8 콘솔 실행), `scripts/test.bat` (`;` 클래스패스 테스트 실행).

### 4.2 다중 루트 및 패키지 필터링 규칙
- 각 `source.root`에서 지정된 `base.package` 하위 디렉터리가 존재하면 해당 하위만 스캔하고, 해당 루트에 일치하는 패키지 폴더가 하나도 없으면 루트 전체를 폴백 스캔
- 여러 `source.root` 간 중복 수집되는 파일은 `toRealPath()` 기준으로 중복 제거 후 단일 `JavacTask.parse()` 배치로 통합 파싱
- AST의 `package` 선언부가 지정된 `base.package` 목록 중 하나라도 `pkg.equals(base) || pkg.startsWith(base + ".")`를 만족하는 파일만 인덱싱 (`com.demo` 지정 시 `com.demoextra` 오매칭 방지)
- 서로 다른 `source.root`에 동일 FQN 클래스가 중복 존재하면 **앞에 지정된 `source.root` 우선 유지**(classpath 관례)하고 `stderr`에 `[WARN]` 경고 출력
- 대상 패키지 목록 외부 클래스에 대한 호출은 모두 무시

### 4.3 출발 클래스 및 오버로드 메소드 선택 규칙
- **클래스 해석 우선순위**:
  1. FQN 정확 일치
  2. `basePackage + "." + input` 일치
  3. 단순 클래스명(`SimpleName`) 일치 (유일할 때 선택, 2개 이상 중복 시 후보 FQN 목록과 파일 경로를 출력하며 오류 반환)
  4. 중첩 클래스 접미사(`Outer.Inner`) 일치
- **오버로드 메소드 선택(`1..n`)**:
  - 클래스 본문 내 선언 순서 기준으로 동일 이름 메소드에 `1..n` 번호(`declarationOrder`) 부여
  - 메소드가 1개뿐이면 번호 없이 자동 선택
  - 2개 이상 존재하고 번호가 미지정이면 선언 순서 `1..n`별 시그니처와 선언 라인 번호를 안내하고 종료 코드 `1` 반환
  - `overload.index = <번호>` 또는 `start.method = <이름>#<번호>`로 특정 오버로드 지정 가능 (둘 다 지정 시 값이 다르면 오류)

### 4.4 AST 파싱 및 타입 추론 전략
- `JavacTask.parse()`로 구문 분석만 수행(`-proc:none`)하므로 외부 JAR 의존성이 없어도 파싱 성공
- 일부 파일에 문법 오류가 있어도 `DiagnosticCollector`에 경고로 기록하고 나머지 파일 분석을 지속
- **추론 가능한 수신자 및 표현식**:
  - `this`, `super`, `Outer.this`, 암묵적 동일 클래스 및 상위/외부 클래스 메소드 호출
  - 멤버 필드(상속 계층 포함), 메소드 파라미터, 블록/루프/예외/람다/JDK 17 `instanceof` 패턴 매칭 로컬 변수
  - `var` 지역 변수 및 향상된 `for (var item : collection)` 루프 변수 (`JavacTask.parse()`에서 `var` 타입 노드가 `null`인 특성 처리)
  - 정적 클래스 호출(`Helper.calc()`) 및 `import static` (단일/와일드카드)
  - 메소드 체이닝(`a.getB().run()`), 괄호/캐스팅/삼항 연산자/배열 접근
  - 람다식 본문 내부 호출 및 메소드 레퍼런스(`this::audit`, `Service::run`, `Order::new`)
  - JDK 표준 래퍼/컬렉션 제네릭 언래핑: `Optional<T>`, `List<T>`, `Set<T>`, `Collection<T>`, `Stream<T>`, `Iterator<T>`, `Map<K, V>`, `Supplier<T>`, `Future<T>`, `CompletableFuture<T>` 등
  - 패키지 경계 정규화(`qualifyTypeRef`): 다른 패키지의 클래스에 선언된 필드/반환 타입/레코드 컴포넌트 타입을 선언 클래스의 import/패키지 컨텍스트 기준으로 FQN 변환하여, 호출부에서 해당 타입을 직접 import하지 않은 체이닝 호출도 정확히 해석

### 4.5 인터페이스 및 상속 다형성 탐색
- 대상이 `interface`이거나 `abstract` 메소드(또는 본문이 없는 메소드)인 경우:
  - `ProjectIndex.findConcreteSubtypes()`로 대상 패키지 내 모든 구체 구현체(`implements` / 다단계 `extends`)를 탐색
  - 각 구현체의 실제 구현 메소드로 연결하고, `viaInterface` 필드에 원래 호출된 인터페이스/추상 타입 FQN 기록
  - 구현체가 전혀 없는 인터페이스(예: MyBatis Mapper, Spring Data Repository)는 호출 경계를 보존하기 위해 인터페이스 자체를 리프 노드(`children: []`)로 기록
  - `default` 메소드가 있고 오버라이드 구현체가 없는 경우 `default` 메소드 본문을 탐색
- `super.method()` 호출은 다형성 디스패치 없이 상위 클래스 체인에서 직접 탐색

### 4.6 생성자(`<init>`) 및 Getter/Setter 제외 정책
- **`toMethod == "<init>"` 제외**:
  - `new TargetClass(...)`, 생성자 내부 `this(...)` / `super(...)`, 생성자 레퍼런스 `TargetClass::new` 등 피호출 메소드가 `<init>`인 호출은 호출 트리에서 제외 (`CallTreeBuilder.recordEdge` 및 `TypeResolver` 이중 방어)
  - 단, `new TargetClass(argHelper.get())`의 인자 내부 호출, 익명 클래스 본문 호출, 그리고 `var v = new TargetClass(); v.run()` / `new TargetClass().run()` 같은 후속 메소드 호출을 위한 타입 추론은 정상 유지
  - 출발점(`fromMethod`) 자체를 생성자로 지정하는 것은 계속 허용 (`start.method = <init>` 또는 `start.method = <클래스단순명>`)
- **Getter / Setter 제외**:
  - 명시적 Getter: 0파라미터, 비-`void`, `get[A-Z]...` / `is[A-Z]...` (또는 `record` 컴포넌트 접근자)이며 본문이 단일 `return field;` / `return this.field;`인 경우 제외
  - 명시적 Setter: 1파라미터, `set[A-Z]...`이며 본문이 단일 `this.field = param;` / `field = param;` (선택적 `return this;`)인 경우 제외
  - Lombok `@Getter` / `@Setter` / `@Data` / `@Value` 및 `record` 암묵적 접근자 호출은 트리에서 제외
  - **체이닝 예외 보장**: `dto.getCustomer().verify()` 또는 `item.product().checkStock()`처럼 제외 대상 Getter/레코드 접근자를 거쳐 다음 메소드를 호출할 때, Getter 자체는 트리에 기록하지 않되 반환 타입(`Customer`, `Product`)은 정상 추론하여 후속 메소드(`verify`, `checkStock`)를 추적
  - **비단순 비즈니스 메소드 보존**: 이름이 `get...()` 형태라도 본문에 실제 로직(예: `getOrderReport()` -> `repository.findAllSummary()`)이 있으면 Getter로 간주하지 않고 정상 추적

### 4.7 호출 라인 집계, 순환 참조 및 깊이 제어
- **호출 라인 번호 (`callMethodLines`)**:
  - 동일 메소드 내에서 같은 대상 메소드를 여러 위치(분기/반복문 포함)에서 호출하면 하나의 `CallNode`로 병합하고, 호출 라인 번호를 중복 제거 후 오름차순 `List<Long>`으로 기록
  - 멀티라인 체이닝(`a()\n .b()`)에서는 리시버 시작 줄이 아니라 실제 메소드명이 위치한 줄 번호를 기록
  - 출력 순서는 최초 호출 라인 번호 오름차순(동일 라인은 실행 순서)으로 정렬
- **순환 호출 방지 (`recursive`)**:
  - 현재 DFS 호출 스택(`activeStack`)에 이미 존재하는 `MethodKey`를 다시 만나면 재귀를 중단하고 `recursive: true`, `children: []`로 기록
- **탐색 깊이 제한 (`truncated`)**:
  - `maxDepth > 0`이고 현재 깊이가 `maxDepth`에 도달했으며 대상 메소드에 본문이 있는 경우, 더 이상 내려가지 않고 `truncated: true`, `children: []`로 기록

---

## 5. 출력 JSON 스키마

```json
{
  "root": {
    "className": "com.demo.controller.OrderController",
    "methodName": "createOrder",
    "signature": "createOrder(OrderDto, List<OrderItem>, Optional<OrderService>)",
    "overloadIndex": 1,
    "filePath": "com/demo/controller/OrderController.java",
    "declarationLine": 21
  },
  "calls": [
    {
      "fromClass": "com.demo.controller.OrderController",
      "toClass": "com.demo.service.OrderServiceImpl",
      "fromMethod": "createOrder",
      "toMethod": "process",
      "callMethodLines": [29, 31],
      "viaInterface": "com.demo.service.OrderService",
      "recursive": false,
      "truncated": false,
      "children": [
        {
          "fromClass": "com.demo.service.OrderServiceImpl",
          "toClass": "com.demo.repo.OrderRepository",
          "fromMethod": "process",
          "toMethod": "save",
          "callMethodLines": [17],
          "recursive": false,
          "truncated": false,
          "children": []
        }
      ]
    }
  ]
}
```

### 필드 정의

| 경로 | 타입 | 설명 |
|---|---|---|
| `root.className` | `string` | 출발 클래스 FQN |
| `root.methodName` | `string` | 출발 메소드명 (생성자는 `"<init>"`) |
| `root.signature` | `string` | 출발 메소드 시그니처 |
| `root.overloadIndex` | `number` | 클래스 내 선언 순서 기준 오버로드 번호 (`1..n`) |
| `root.filePath` | `string` | `sourceRoot` 기준 상대 파일 경로 |
| `root.declarationLine` | `number` | 출발 메소드 선언 라인 번호 |
| `calls[].fromClass` | `string` | 호출자 클래스 FQN |
| `calls[].toClass` | `string` | 피호출자 클래스 FQN |
| `calls[].fromMethod` | `string` | 호출자 메소드명 |
| `calls[].toMethod` | `string` | 피호출자 메소드명 (`<init>`은 추적 제외) |
| `calls[].callMethodLines` | `number[]` | 호출이 발생한 1-based 소스 라인 번호 목록 (오름차순, 중복 제거) |
| `calls[].viaInterface` | `string` (선택) | 인터페이스/추상 타입을 통해 구현체로 디스패치된 경우 원 인터페이스/추상 클래스 FQN (해당 없으면 생략) |
| `calls[].recursive` | `boolean` | 호출 스택 내 순환 참조 감지로 탐색 중단 여부 |
| `calls[].truncated` | `boolean` | `max.depth` 도달로 하위 탐색 중단 여부 |
| `calls[].children` | `CallNode[]` | 피호출자 내부에서 이어지는 하위 호출 노드 목록 |

---

## 6. 검증 및 테스트 내역

`src/test/java/finder/MainTest.java`에서 아래 9개 테스트 시나리오를 `make clean && make test && make jar`로 검증 완료했습니다.

1. `testRuntimeIsJdk17`: 실행 런타임이 JDK 17인지 검증
2. `testIniParsingAndErrorHandling`: `settings.ini` 미존재 시 `settings.ini.sample` 안내, UTF-8 BOM/주석(`#`, `;`)/섹션/따옴표/상대 경로/`start.method = execute#2` 파싱, 미등록 키 오류 검증
3. `testWindowsPathHandlingAndSymlinkSourceRoot`: Windows 스타일 `\` 상대 경로(`src\nested`, `out\sub\result.json`)의 macOS/Linux 호환, POSIX에서 Windows 드라이브 절대 경로(`C:\...`) 명확 오류 안내, 심볼릭 링크 `source.root`의 안전한 `relativize()` 검증
4. `testMultiSourceRootAndMultiBasePackage`: 공백·따옴표 포함 다중 `source.root` 및 다중 `base.package` 컴마 파싱, 프로젝트·패키지 간 인터페이스→구현체 호출 추적, 동일 FQN 중복 시 앞선 `source.root` 우선 및 `[WARN]` 기록, 미존재 루트 즉시 오류 검증
3. `testUncompiledSourcesFullScenario`:
   - 존재하지 않는 외부 프레임워크/Lombok import를 포함한 미컴파일 소스 파싱
   - 명시적 Getter/Setter, Lombok `@Getter`/`@Setter`, `record` 접근자 제외 검증
   - Lombok Getter 및 `record` 접근자 체이닝(`dto.getCustomer().verify()`, `item.product().checkStock()`)을 통한 패키지 간 타입 추론 및 호출 추적 검증
   - `new OrderValidator(...)` 등 `toMethod == "<init>"` 호출 제외 검증 + `var` 지역 변수(`validator.validate()`) 후속 호출 추적 유지 검증
   - 인터페이스(`OrderService`) -> 구현체(`OrderServiceImpl`) 다형성 디스패치, `viaInterface` 기록, `if`/`else` 양 분기 호출 라인 2건 집계 검증
   - `super.logBase()` 상속 호출, `import static` 호출(`calculateTax`), 미구현 인터페이스 리프(`OrderRepository.save`) 유지 검증
   - 메소드 레퍼런스(`this::auditItem`), `Optional<OrderService>.orElseThrow().getOrderReport()` 비단순 `get*` 비즈니스 메소드 추적 검증
   - 패키지 접두사 함정(`com.demoextra`) 제외 검증
4. `testOverloadSelectionAndAmbiguity`: 오버로드 미지정 시 `1..n` 목록 및 `settings.ini` 안내 오류, `overload.index = 2` 및 `start.method = work#3` 선택 검증
5. `testSimpleClassNameAmbiguityAndFqn`: 동명 단순 클래스명 중복 오류 안내 및 FQN 정상 해석 검증
6. `testRecursionAndMutualRecursion`: 직접 재귀(`ping -> ping`) 및 상호 재귀(`ping -> pong -> ping`)의 `recursive: true` 중단 검증
7. `testMaxDepthTruncation`: `max.depth = 2` 설정 시 깊이 초과 노드의 `truncated: true` 절단 검증
8. `testJsonEscapingAndFileOutput`: JSON 문자열 이스케이프 및 `output.file` 파일 저장 검증
9. `testSampleSettingsSelfAnalysis`: `settings.ini.sample`을 직접 로드해 본 프로젝트(`finder.Main#main`) 자체 분석 및 `python3 -m json.tool`을 통한 JSON 문법 검증

---

## 7. 알려진 제약 사항 및 향후 과제

### 제약 사항 (미컴파일 정적 분석의 본질적 한계)
- 리플렉션(`Method.invoke`), 동적 프록시, Spring 이벤트(`ApplicationEventPublisher.publishEvent`) 등 비명시적 런타임 호출은 추적 대상 외
- 외부 라이브러리 전용 제네릭/빌더 반환 타입을 경유하는 호출은 외부 라이브러리 소스가 없어 타입 추론이 제한될 수 있음
- 동일 이름·동일 arity 오버로드 호출 시 인자 타입 추론이 모두 불가능한 경우 첫 번째 후보가 선택됨

### 향후 과제 및 HTML 뷰어 구현 현황

#### HTML 트리-노드 뷰어 구현 완료 (`html/jsf.*` + `scripts/minify.py`)
- **레이아웃 (시안 D · Flame & Split IDE)**: 상단 HiDPI HTML `<canvas>` Icicle/Flame 호출 맵 + 하단 좌측 Call Hierarchy Tree + 하단 우측 Call Stack & Inspector (상하/좌우 리사이저 지원)
- **Icicle 수평 확대/축소 & 패닝**: `ICICLE CALL MAP` 헤더의 지수 곡선 슬라이더(`100% ~ 1200%`, `−`/`+` 버튼 및 배율 클릭 `100%` 복원), `Ctrl/Cmd+휠`(트랙패드 핀치 줌), 캔버스 드래그 패닝, `Shift+휠`/좌우 스크롤, 가로 뷰포트 컬링 및 좌측 고정 라벨, 하단 수평 스크롤바 인디케이터 지원
- **외부 의존성 0개**: `html/jsf.html`, `html/jsf.css`, `html/jsf.js`, `html/jsf.svg` (Google Material Symbols Outlined `<symbol>` 스프라이트 + `file://` CORS 대비 인라인 폴백)
- **Minifier 스크립트**: `scripts/minify.py` (순수 Python 3 표준 라이브러리)로 `html/jsf.min.{html,css,js,svg}` 자동 생성 (`make minify-html`)
- **다크 / 라이트 테마 토글**: `data-theme="dark|light"` + `localStorage` 저장 + Canvas 실시간 팔레트 재렌더링
- **클래스 목록 / 메소드 목록 검색 가능 체크박스 콤보 & `get`/`set` 숨기기**:
  - 상단 상태바 `패키지 그룹` 우측에 배치(호출 빈도 내림차순 정렬, 메소드명 기준 일괄 필터)
  - `get 숨기기` / `set 숨기기` 토글 버튼을 `메소드 목록` 콤보 내부 `전체 해제` 우측에 배치
  - 클래스 체크 해제 또는 `get`/`set` 숨기기 활성화 시 해당·연쇄 하위 메소드를 메소드 목록에서 즉시 **언체크 + 비활성화**(`클래스 숨김`/`get 숨김`/`set 숨김`/`상위 숨김` 배지, 빈도 `0`)하고 상단 `메소드 목록 (체크수/전체)` 카운트와 Icicle 캔버스·패키지 칩·콜 트리·통계·검색·하위노드 복사에 일괄 반영(루트 전용 항목은 `ROOT` 고정)
- **그룹화된 100 / 200 / 300 색상 체계 (8개 패키지 팔레트)**:
  - 미선택(`DIMMED`): 비관련 브랜치 저투명도(`opacity: 0.28~0.30`) 처리
  - `100` (선택할 노드): 현재 선택 노드의 하위 자식/탐색 후보 노드
  - `200` (선택한 경로): 루트부터 현재 노드 직전까지의 조상 호출 경로
  - `300` (현재 노드): 현재 포커스된 액티브 노드 (고대비 텍스트 + 포커스 링)
- **선택 노드 정보 복사**:
  - `패키지 포함` / `패키지 제외` 토글: 복사 버튼 좌측에서 FQN(`a.b.c.Aclass.Bmethod`) ↔ 단순 클래스명(`Aclass.Bmethod`) 형식 전환 (`viaInterface`에도 동일 적용)
  - `현재노드`: 선택된 현재 노드 정보 복사
  - `상위노드`: 루트(시작)부터 현재 선택 노드까지의 상위 경로 전체 복사
  - `하위노드`: 현재 선택 노드를 포함한 하위 서브트리 전체 복사 (`navigator.clipboard` + `execCommand` 폴백)

#### 향후 과제
- 대형 코드베이스에서 공통 유틸리티 메소드의 중복 전개로 JSON이 비대해질 경우를 대비한 중복 노드 축약/참조 옵션 검토
