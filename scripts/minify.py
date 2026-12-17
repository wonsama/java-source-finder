#!/usr/bin/env python3
"""
Zero-dependency asset minifier for java-source-finder (html/jsf.* -> html/jsf.min.*).
Supports HTML, CSS, JS (token-aware), and SVG without external packages.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parent.parent
HTML_DIR = ROOT_DIR / "html"


def minify_css(text: str) -> str:
    """Minify CSS while preserving strings and spaces inside calc()."""
    out: list[str] = []
    i = 0
    n = len(text)
    in_string: str | None = None

    while i < n:
        ch = text[i]
        if in_string:
            out.append(ch)
            if ch == "\\" and i + 1 < n:
                out.append(text[i + 1])
                i += 2
                continue
            if ch == in_string:
                in_string = None
            i += 1
            continue

        if ch in ("'", '"'):
            in_string = ch
            out.append(ch)
            i += 1
            continue

        # Block comment
        if ch == "/" and i + 1 < n and text[i + 1] == "*":
            end = text.find("*/", i + 2)
            i = n if end == -1 else end + 2
            continue

        if ch.isspace():
            if out and not out[-1].isspace():
                out.append(" ")
            i += 1
            continue

        out.append(ch)
        i += 1

    css = "".join(out).strip()

    # Protect calc(...) expressions from stripping spaces around + and -
    calc_blocks: list[str] = []

    def _save_calc(match: re.Match[str]) -> str:
        calc_blocks.append(match.group(0))
        return f"__CALC_{len(calc_blocks) - 1}__"

    css = re.sub(r"calc\([^()]*\)", _save_calc, css)
    css = re.sub(r"\s*([{}:;,>~])\s*", r"\1", css)
    css = css.replace(";}", "}")
    css = re.sub(r"\s+", " ", css)

    for idx, block in enumerate(calc_blocks):
        cleaned = re.sub(r"\s+", " ", block)
        cleaned = re.sub(r"\(\s+", "(", cleaned)
        cleaned = re.sub(r"\s+\)", ")", cleaned)
        css = css.replace(f"__CALC_{idx}__", cleaned)

    return css.strip()


def _can_precede_regex(prev_token: str) -> bool:
    if not prev_token:
        return True
    if prev_token in (
        "(", "[", "{", ",", ";", ":", "?", "=", "!", "&", "|", "^",
        "+", "-", "*", "%", "<", ">", "~", "\n", "=>",
    ):
        return True
    if prev_token in (
        "return", "case", "throw", "in", "of", "typeof", "void",
        "delete", "do", "else", "yield", "await", "new",
    ):
        return True
    return False


def _is_ident_char(ch: str) -> bool:
    return ch.isalnum() or ch in ("_", "$")


def minify_js(text: str) -> str:
    """
    Safe token-preserving JS minifier:
    - Preserves string literals, template literals, and regex literals
    - Strips // and /* */ comments
    - Collapses horizontal whitespace and trims blank lines while preserving
      newlines where needed for ASI safety
    """
    out: list[str] = []
    i = 0
    n = len(text)
    prev_sig_token = ""

    def emit(s: str, sig: str | None = None) -> None:
        nonlocal prev_sig_token
        out.append(s)
        if sig is not None:
            prev_sig_token = sig

    while i < n:
        ch = text[i]

        # Line comment
        if ch == "/" and i + 1 < n and text[i + 1] == "/":
            nl = text.find("\n", i + 2)
            i = n if nl == -1 else nl
            continue

        # Block comment
        if ch == "/" and i + 1 < n and text[i + 1] == "*":
            end = text.find("*/", i + 2)
            chunk = text[i:n if end == -1 else end + 2]
            if "\n" in chunk and out and out[-1] != "\n":
                out.append("\n")
                prev_sig_token = "\n"
            i = n if end == -1 else end + 2
            continue

        # Single / Double quoted string
        if ch in ("'", '"'):
            quote = ch
            start = i
            i += 1
            while i < n:
                c = text[i]
                if c == "\\" and i + 1 < n:
                    i += 2
                    continue
                if c == quote:
                    i += 1
                    break
                i += 1
            emit(text[start:i], "STR")
            continue

        # Template literal (preserving inner expressions safely)
        if ch == "`":
            start = i
            i += 1
            brace_depth = 0
            while i < n:
                c = text[i]
                if c == "\\" and i + 1 < n:
                    i += 2
                    continue
                if brace_depth == 0:
                    if c == "`":
                        i += 1
                        break
                    if c == "$" and i + 1 < n and text[i + 1] == "{":
                        brace_depth = 1
                        i += 2
                        continue
                else:
                    if c == "{":
                        brace_depth += 1
                    elif c == "}":
                        brace_depth -= 1
                i += 1
            emit(text[start:i], "TPL")
            continue

        # Regex literal
        if ch == "/" and _can_precede_regex(prev_sig_token):
            start = i
            i += 1
            in_class = False
            while i < n:
                c = text[i]
                if c == "\\" and i + 1 < n:
                    i += 2
                    continue
                if c == "[":
                    in_class = True
                elif c == "]":
                    in_class = False
                elif c == "/" and not in_class:
                    i += 1
                    while i < n and text[i].isalpha():
                        i += 1
                    break
                elif c == "\n":
                    break
                i += 1
            emit(text[start:i], "REG")
            continue

        # Whitespace
        if ch.isspace():
            has_newline = False
            while i < n and text[i].isspace():
                if text[i] == "\n":
                    has_newline = True
                i += 1
            if not out:
                continue
            prev_char = out[-1][-1] if out[-1] else ""
            next_char = text[i] if i < n else ""
            if not next_char:
                continue

            if has_newline:
                # Omit newline after/before tokens that cannot trigger ASI
                if (
                    prev_char in ("{", ";", ",", "(", "[", ":", "?", "=", "&", "|", ".")
                    or next_char in ("}", ")", "]", ".", "?", ":")
                ):
                    continue
                if out[-1] != "\n":
                    out.append("\n")
                    prev_sig_token = "\n"
            else:
                # Keep space between adjacent identifier chars or ++/-- ambiguity
                if (_is_ident_char(prev_char) and _is_ident_char(next_char)) or (
                    prev_char in ("+", "-") and prev_char == next_char
                ):
                    out.append(" ")
            continue

        # Identifier / Keyword
        if _is_ident_char(ch):
            start = i
            i += 1
            while i < n and _is_ident_char(text[i]):
                i += 1
            word = text[start:i]
            emit(word, word)
            continue

        # Arrow =>
        if ch == "=" and i + 1 < n and text[i + 1] == ">":
            emit("=>", "=>")
            i += 2
            continue

        # Punctuator
        emit(ch, ch)
        i += 1

    # Strip spaces around safe punctuators only on non-string segments was already handled in loop
    return "".join(out).strip()


def minify_svg(text: str) -> str:
    """Minify SVG sprite file."""
    svg = re.sub(r"<!--.*?-->", "", text, flags=re.DOTALL)
    svg = re.sub(r">\s+<", "><", svg)
    svg = re.sub(r"\s{2,}", " ", svg)
    return svg.strip()


def minify_html(text: str) -> str:
    """Minify HTML and rewrite jsf.{css,js,svg} references to jsf.min.{css,js,svg}."""
    html = re.sub(r"<!--.*?-->", "", text, flags=re.DOTALL)
    html = html.replace('href="jsf.css"', 'href="jsf.min.css"')
    html = html.replace('src="jsf.js"', 'src="jsf.min.js"')
    html = html.replace("jsf.svg#", "jsf.min.svg#")
    html = html.replace("'jsf.svg'", "'jsf.min.svg'")
    html = html.replace('"jsf.svg"', '"jsf.min.svg"')
    html = re.sub(r">\s+<", "><", html)
    html = re.sub(r"\s{2,}", " ", html)
    return html.strip()


def process_file(src: Path, dst: Path, minifier) -> tuple[int, int]:
    raw = src.read_text(encoding="utf-8")
    minified = minifier(raw)
    dst.write_text(minified, encoding="utf-8")
    return len(raw.encode("utf-8")), len(minified.encode("utf-8"))


def main() -> int:
    targets = [
        ("jsf.svg", "jsf.min.svg", minify_svg),
        ("jsf.css", "jsf.min.css", minify_css),
        ("jsf.js", "jsf.min.js", minify_js),
        ("jsf.html", "jsf.min.html", minify_html),
    ]

    if not HTML_DIR.is_dir():
        print(f"오류: html 디렉터리를 찾을 수 없습니다: {HTML_DIR}", file=sys.stderr)
        return 1

    print(f"Minifying assets in {HTML_DIR} ...")
    for src_name, dst_name, fn in targets:
        src = HTML_DIR / src_name
        dst = HTML_DIR / dst_name
        if not src.exists():
            print(f"  [SKIP] {src_name} 없음", file=sys.stderr)
            continue
        raw_bytes, min_bytes = process_file(src, dst, fn)
        ratio = (1.0 - (min_bytes / raw_bytes)) * 100.0 if raw_bytes > 0 else 0.0
        print(f"  {src_name:10s} -> {dst_name:14s}  ({raw_bytes:,} B -> {min_bytes:,} B, -{ratio:.1f}%)")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
