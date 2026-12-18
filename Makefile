# Pure JDK 17 Makefile (No external dependencies)

APP_NAME := java-source-finder
MAIN_CLASS := finder.Main
TEST_CLASS := finder.MainTest

# Detect JDK 17 on macOS first, fall back to JAVA_HOME or PATH
JDK17_HOME := $(shell /usr/libexec/java_home -v 17 2>/dev/null || echo "$${JAVA_HOME}")

ifneq ($(strip $(JDK17_HOME)),)
JAVA  := $(JDK17_HOME)/bin/java
JAVAC := $(JDK17_HOME)/bin/javac
JAR   := $(JDK17_HOME)/bin/jar
else
JAVA  := java
JAVAC := javac
JAR   := jar
endif

SRC_DIR      := src/main/java
TEST_DIR     := src/test/java
BUILD_DIR    := build
CLASSES_DIR  := $(BUILD_DIR)/classes
TEST_CLASSES := $(BUILD_DIR)/test-classes
JAR_FILE     := $(BUILD_DIR)/$(APP_NAME).jar

JAVAC_FLAGS  := --release 17 -encoding UTF-8 -Xlint:all -Werror
JAVA_SOURCES := $(shell find $(SRC_DIR) -name '*.java')
TEST_SOURCES := $(shell find $(TEST_DIR) -name '*.java')

.PHONY: all check-jdk build run test jar minify-html clean help

all: build

help:
	@echo "사용 가능한 명령어:"
	@echo "  make check-jdk           JDK 17 경로 및 버전 확인"
	@echo "  make build               메인 소스 컴파일 (JDK 17)"
	@echo "  make run                 프로젝트 루트의 settings.ini 기반으로 실행"
	@echo "  make test                테스트 컴파일 및 실행 (assert 활성화)"
	@echo "  make jar                 실행 가능한 JAR 패키징 ($(JAR_FILE))"
	@echo "  make minify-html         html/jsf.* 파일들을 html/jsf.min.* 으로 압축"
	@echo "  make clean               빌드 산출물 삭제"

check-jdk:
	@echo "JDK17_HOME: $(JDK17_HOME)"
	@"$(JAVA)" -version
	@"$(JAVAC)" -version

build:
	@mkdir -p $(CLASSES_DIR)
	@"$(JAVAC)" $(JAVAC_FLAGS) -d $(CLASSES_DIR) $(JAVA_SOURCES)
	@echo "Build succeeded -> $(CLASSES_DIR)" >&2

run: build
	@"$(JAVA)" -cp $(CLASSES_DIR) $(MAIN_CLASS)

test: build
	@mkdir -p $(TEST_CLASSES)
	@"$(JAVAC)" $(JAVAC_FLAGS) -cp $(CLASSES_DIR) -d $(TEST_CLASSES) $(TEST_SOURCES)
	@"$(JAVA)" -ea -cp $(TEST_CLASSES):$(CLASSES_DIR) $(TEST_CLASS)

jar: build
	@"$(JAR)" --create --file $(JAR_FILE) --main-class $(MAIN_CLASS) -C $(CLASSES_DIR) .
	@echo "JAR created -> $(JAR_FILE)"

minify-html:
	@python3 scripts/minify.py

clean:
	@rm -rf $(BUILD_DIR)
	@echo "Cleaned $(BUILD_DIR)"
