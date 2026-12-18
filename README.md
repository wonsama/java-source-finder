# java-source-finder

외부 라이브러리 없이 순수 **JDK 17**(`jdk.compiler` AST API)만으로 컴파일되지 않은 Java 소스의 메소드 호출 관계를 분석해 계층형 JSON 트리로 출력하는 애플리케이션입니다.

## 주요 기능

- **미컴파일 소스 분석**: JDK 17 표준 `JavacTask.parse()`를 사용하여 외부 라이브러리 JAR이나 컴파일 결과 없이 `.java` 소스만으로 AST 분석
- **`settings.ini` 기반 설정**: 프로젝트 루트의 `settings.ini` 파일에서 분석 대상과 옵션을 읽어 실행 (CLI 인자 없음)
- **멀티 프로젝트 & 다중 패키지 범위 지원**: `source.root`와 `base.package`에 컴마(`,`)로 여러 프로젝트 경로·패키지를 지정해 프로젝트 경계를 넘는 호출 관계까지 통합 추적 (중복 FQN은 먼저 지정된 `source.root` 우선)
- **인터페이스 / 상속 탐색**: 인터페이스 및 추상 클래스 메소드 호출 시 대상 패키지 내 구현체(`implements`)와 상속 계층(`extends`, `super`)까지 추적 (구현체가 없는 Repository/Mapper 인터페이스는 리프 노드로 유지)
- **생성자(`<init>`) 및 Getter/Setter 제외**: `toMethod`가 `<init>`인 생성자 호출(`new Foo()`, `this(...)`, `super(...)`, `Foo::new`)과 단순 Getter/Setter(명시적 getter/setter, Lombok `@Getter`/`@Setter`, Java `record` 접근자)는 추적에서 제외하되, `var v = new Foo(); v.run()` / `dto.getCustomer().verify()` 같은 후속 호출의 타입 추론은 유지
- **단순명/FQN 클래스 지정 & 오버로드 선택(`1..n`)**: 클래스는 단순명 또는 FQN 지원, 오버로드 메소드는 클래스 내 선언 순서 기준 `overload.index = <번호>` 또는 `start.method = <이름>#<번호>`로 선택 가능
- **순환 호출 및 깊이 제한**: 직접/상호 재귀 호출을 감지해 `recursive: true`로 중단하며 `max.depth`로 탐색 깊이 제한 가능

## 요구 사항

- JDK 17 (로컬 설치 경로: `/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home`)
- `make` (macOS 기본 포함)

## 설정 방법 (`settings.ini`)

프로젝트 루트의 `settings.ini.sample`을 복사해 `settings.ini`를 생성한 뒤 값을 수정합니다 (`settings.ini`는 `.gitignore`에 등록되어 로컬 전용으로 관리됩니다).

```bash
cp settings.ini.sample settings.ini
```

```ini
[finder]
# [필수] 분석할 Java 소스 루트 경로 (컴마(,)로 다중 프로젝트 지정 가능, 상대 경로는 settings.ini 기준)
source.root = src/main/java

# [필수] 탐색 대상 패키지명 (하위 패키지 포함, 컴마(,)로 다중 패키지 지정 가능)
base.package = finder

# [필수] 출발 클래스명 (단순명 또는 FQN)
start.class = Main

# [필수] 출발 메소드명 (생성자는 <init> 또는 클래스명, 오버로드는 이름#번호 가능)
start.method = main

# [선택] 클래스 내 선언 순서 기준 오버로드 번호 (1..n)
overload.index =

# [선택] 결과 JSON 저장 파일 경로 (비워두면 표준 출력 stdout)
output.file =

# [선택] 최대 탐색 깊이 (기본값: 50, 0 이하이면 무제한)
max.depth = 50
```

## 빌드 및 실행

### macOS / Linux (`make`)

```bash
# JDK 17 확인
make check-jdk

# 컴파일
make build

# settings.ini 기반으로 실행
make run

# 테스트 실행 (java -ea)
make test

# 실행 가능한 JAR 생성 및 실행 (프로젝트 루트의 settings.ini 참조)
make jar
"$(/usr/libexec/java_home -v 17)/bin/java" -jar build/java-source-finder.jar

# HTML 뷰어 min 파일 생성 (scripts/minify.py -> html/jsf.min.*)
make minify-html

# 빌드 산출물 정리
make clean
```

### Windows (`scripts\*.bat`)

```bat
:: 컴파일 및 JAR 생성 (build\java-source-finder.jar)
scripts\build.bat

:: settings.ini 기반으로 실행 (JAR 미존재 시 자동 빌드)
scripts\run.bat

:: 테스트 실행
scripts\test.bat
```

> `settings.ini`에서 `source.root = C:\work\demo\src\main\java`처럼 단일 백슬래시 경로를 그대로 사용할 수 있으며, `src\main\java` 형태의 상대 경로는 macOS/Linux에서도 자동으로 `/`로 정규화되어 동작합니다.

## HTML 트리 뷰어 (`html/jsf.html` / `html/jsf.min.html`)

외부 라이브러리 없이 순수 HTML/CSS/JS/SVG(Google Material Symbols 스프라이트)로 작성된 **Flame & Split IDE** 스타일 단일 페이지 뷰어입니다.

- **열기**: `html/jsf.html` 또는 `html/jsf.min.html`을 브라우저에서 열고 생성된 JSON(`out.json` 등)을 파일 선택 또는 드래그&드롭으로 불러옵니다. (`file://` 로컬 실행 시에도 인라인 SVG 폴백으로 아이콘이 정상 표시됩니다.)
- **주요 기능**:
  - 상단 **Icicle / Flame Call Map (`<canvas>`)**: 블록 클릭(선택), 더블클릭(서브트리 줌인), **수평 확대/축소 슬라이더(`100% ~ 1200%`)**, 드래그 패닝, `Ctrl/Cmd+휠`(핀치 줌) 및 좌우/상하 스크롤, 호버 툴팁
  - 하단 좌측 **Call Hierarchy Tree**: 접기/펼치기, 실시간 검색, `get 숨기기` / `set 숨기기` 토글, **클래스 목록·메소드 목록 검색 가능 체크박스 콤보 필터**(빈도순 정렬·일괄 필터), "선택 경로만" 필터
  - 하단 우측 **Call Stack & Inspector**: 시작(Root) → 현재 노드까지의 호출 경로 표시 및 **현재노드 / 상위노드 / 하위노드** 복사 기능
  - **다크 / 라이트 테마 토글** (브라우저 `localStorage` 저장)
  - **패키지 그룹화 100 / 200 / 300 색상 체계**: 미선택(`DIMMED`), 선택할 노드(`100`), 선택한 경로(`200`), 현재 노드(`300`)

## 디렉터리 구조

```text
.
├── Makefile
├── README.md
├── settings.ini.sample
├── docs/
│   └── spec.md
├── html/
│   ├── jsf.html / jsf.min.html         # 단일 페이지 트리 뷰어
│   ├── jsf.css  / jsf.min.css          # 다크/라이트 및 100/200/300 그룹 색상 테마
│   ├── jsf.js   / jsf.min.js           # Icicle Canvas, 트리 동기화, 복사 기능
│   └── jsf.svg  / jsf.min.svg          # Google Material Symbols SVG 스프라이트
├── scripts/
│   ├── build.bat                       # Windows 빌드/JAR 패키징 스크립트
│   ├── run.bat                         # Windows 실행 스크립트
│   ├── test.bat                        # Windows 테스트 스크립트
│   └── minify.py                       # 무의존성 Python 3 압축 스크립트
└── src/
    ├── main/java/finder/
    │   ├── Main.java                   # 진입점 (settings.ini 로드 및 실행)
    │   ├── JavaSourceFinder.java       # 분석 파사드
    │   ├── config/FinderConfig.java    # settings.ini 파서 및 설정 모델
    │   ├── parser/JavaSourceParser.java # jdk.compiler AST 파서
    │   ├── index/                      # 클래스/상속/필드/메소드 인덱서
    │   ├── resolver/TypeResolver.java  # 타입 추론, 오버로드 및 다형성 해석
    │   ├── analyzer/CallTreeBuilder.java # 호출 트리 구축 및 라인 집계
    │   ├── json/JsonSerializer.java    # 무의존성 JSON 직렬화
    │   └── model/                      # 도메인 모델
    └── test/java/finder/
        └── MainTest.java               # assert 기반 통합/단위 테스트
```

## 출력 JSON 구조

```json
{
  "root": {
    "className": "com.example.order.OrderController",
    "methodName": "createOrder",
    "signature": "createOrder(OrderDto)",
    "overloadIndex": 1,
    "filePath": "com/example/order/OrderController.java",
    "declarationLine": 18
  },
  "calls": [
    {
      "fromClass": "com.example.order.OrderController",
      "toClass": "com.example.order.OrderServiceImpl",
      "fromMethod": "createOrder",
      "toMethod": "process",
      "callMethodLines": [25, 27],
      "viaInterface": "com.example.order.OrderService",
      "recursive": false,
      "truncated": false,
      "children": []
    }
  ]
}
```
