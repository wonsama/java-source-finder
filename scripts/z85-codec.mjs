import fs from 'node:fs/promises';
import path from 'node:path';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';

// 현재 .mjs 파일이 위치한 디렉토리 경로 계산
const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

// Z85 표준 문자셋 (85개)
const Z85_CHARS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ.-:+=^!/*?&<>()[]{}@%$#";
const DECODER_MAP = new Int8Array(128).fill(-1);
for (let i = 0; i < Z85_CHARS.length; i++) {
    DECODER_MAP[Z85_CHARS.charCodeAt(i)] = i;
}

// --- Z85 인코딩 / 디코딩 ---
function encodeZ85(buffer) {
    // 4바이트 배수 패딩 추가 (0x00)
    const remainder = buffer.length % 4;
    const padded = remainder === 0
        ? buffer
        : Buffer.concat([buffer, Buffer.alloc(4 - remainder)]);

    const result = new Array((padded.length / 4) * 5);
    let outIdx = 0;

    for (let i = 0; i < padded.length; i += 4) {
        let value = padded.readUInt32BE(i);
        for (let j = 4; j >= 0; j--) {
            result[outIdx + j] = Z85_CHARS[value % 85];
            value = Math.floor(value / 85);
        }
        outIdx += 5;
    }
    return result.join('');
}

function decodeZ85(z85Str) {
    const cleanStr = z85Str.trim();
    if (cleanStr.length % 5 !== 0) {
        throw new Error("Z85 문자열의 길이는 반드시 5의 배수여야 합니다.");
    }

    const decoded = Buffer.alloc((cleanStr.length / 5) * 4);
    let outIdx = 0;

    for (let i = 0; i < cleanStr.length; i += 5) {
        let value = 0;
        for (let j = 0; j < 5; j++) {
            const code = cleanStr.charCodeAt(i + j);
            if (code >= 128 || DECODER_MAP[code] === -1) {
                throw new Error(`유효하지 않은 Z85 문자 포함: ${cleanStr[i + j]}`);
            }
            value = value * 85 + DECODER_MAP[code];
        }
        decoded.writeUInt32BE(value >>> 0, outIdx);
        outIdx += 4;
    }
    return decoded;
}

// --- 외부 라이브러리 없는 경량 ZIP 아카이버 (Java ZipInputStream 호환) ---
function createZipBuffer(files) {
    if (files.length > 0xffff) {
        throw new Error(`ZIP 엔트리 최대 개수(65,535)를 초과했습니다: ${files.length}`);
    }

    const localHeaders = [];
    const centralHeaders = [];
    let offset = 0;

    for (const { name, data } of files) {
        const nameBuf = Buffer.from(name, 'utf8');
        const crc = zlib.crc32(data);

        // Local File Header (30 bytes + name)
        const localHeader = Buffer.alloc(30 + nameBuf.length);
        localHeader.writeUInt32LE(0x04034b50, 0); // Signature
        localHeader.writeUInt16LE(20, 4);         // Version needed (2.0)
        localHeader.writeUInt16LE(0x0800, 6);     // General purpose bit flag (UTF-8)
        localHeader.writeUInt16LE(0, 8);          // Compression method (0 = STORED, Gzip이 전체 압축 담당)
        localHeader.writeUInt32LE(crc, 14);       // CRC-32
        localHeader.writeUInt32LE(data.length, 18); // Compressed size
        localHeader.writeUInt32LE(data.length, 22); // Uncompressed size
        localHeader.writeUInt16LE(nameBuf.length, 26);
        nameBuf.copy(localHeader, 30);

        localHeaders.push(localHeader, data);

        // Central Directory Header (46 bytes + name)
        const centralHeader = Buffer.alloc(46 + nameBuf.length);
        centralHeader.writeUInt32LE(0x02014b50, 0); // Signature
        centralHeader.writeUInt16LE(20, 4);         // Version made by
        centralHeader.writeUInt16LE(20, 6);         // Version needed
        centralHeader.writeUInt16LE(0x0800, 8);     // UTF-8 flag
        centralHeader.writeUInt16LE(0, 10);         // Compression method (STORED)
        centralHeader.writeUInt32LE(crc, 16);
        centralHeader.writeUInt32LE(data.length, 20);
        centralHeader.writeUInt32LE(data.length, 24);
        centralHeader.writeUInt16LE(nameBuf.length, 28);
        centralHeader.writeUInt32LE(offset, 42);    // Relative offset of local header
        nameBuf.copy(centralHeader, 46);

        centralHeaders.push(centralHeader);
        offset += localHeader.length + data.length;
    }

    const centralDirBuffer = Buffer.concat(centralHeaders);
    const eocd = Buffer.alloc(22);
    eocd.writeUInt32LE(0x06054b50, 0); // End of central directory signature
    eocd.writeUInt16LE(files.length, 8);
    eocd.writeUInt16LE(files.length, 10);
    eocd.writeUInt32LE(centralDirBuffer.length, 12);
    eocd.writeUInt32LE(offset, 16);

    return Buffer.concat([...localHeaders, centralDirBuffer, eocd]);
}

function extractZipBuffer(zipBuf) {
    // End of Central Directory (EOCD) 찾기
    let eocdOffset = -1;
    for (let i = zipBuf.length - 22; i >= 0; i--) {
        if (zipBuf.readUInt32LE(i) === 0x06054b50) {
            eocdOffset = i;
            break;
        }
    }
    if (eocdOffset === -1) throw new Error("유효한 ZIP 형식이 아닙니다.");

    const totalEntries = zipBuf.readUInt16LE(eocdOffset + 10);
    let cdOffset = zipBuf.readUInt32LE(eocdOffset + 16);
    const extractedFiles = [];

    for (let i = 0; i < totalEntries; i++) {
        if (zipBuf.readUInt32LE(cdOffset) !== 0x02014b50) break;

        const method = zipBuf.readUInt16LE(cdOffset + 10);
        const compSize = zipBuf.readUInt32LE(cdOffset + 20);
        const nameLen = zipBuf.readUInt16LE(cdOffset + 28);
        const extraLen = zipBuf.readUInt16LE(cdOffset + 30);
        const commentLen = zipBuf.readUInt16LE(cdOffset + 32);
        const localHeaderOffset = zipBuf.readUInt32LE(cdOffset + 42);

        const fileName = zipBuf.toString('utf8', cdOffset + 46, cdOffset + 46 + nameLen);

        // Local Header에서 실제 데이터 시작 위치 계산
        const localNameLen = zipBuf.readUInt16LE(localHeaderOffset + 26);
        const localExtraLen = zipBuf.readUInt16LE(localHeaderOffset + 28);
        const dataStart = localHeaderOffset + 30 + localNameLen + localExtraLen;
        const rawData = zipBuf.subarray(dataStart, dataStart + compSize);

        let fileData;
        if (method === 0) {
            fileData = rawData; // STORED
        } else if (method === 8) {
            fileData = zlib.inflateRawSync(rawData); // DEFLATE (Java ZipOutputStream 기본값 호환)
        } else {
            throw new Error(`지원하지 않는 ZIP 압축 방식입니다 (method: ${method})`);
        }

        extractedFiles.push({ name: fileName, data: fileData });
        cdOffset += 46 + nameLen + extraLen + commentLen;
    }

    return extractedFiles;
}

// --- 경로 / excludes 매칭 유틸 ---
function toPosixPath(p) {
    return p.split(path.sep).join('/').replace(/^\.\/+/, '').replace(/\/+$/, '');
}

function globToRegExp(pattern) {
    const escaped = pattern.replace(/[.+^${}()|[\]\\]/g, '\\$&');
    const regexStr = '^' + escaped.replace(/\*/g, '.*').replace(/\?/g, '.') + '$';
    return new RegExp(regexStr);
}

function compileExcludes(rawExcludes) {
    if (!Array.isArray(rawExcludes)) return [];
    const rules = [];
    for (const item of rawExcludes) {
        if (typeof item !== 'string') continue;
        const norm = item.trim().replace(/\\/g, '/').replace(/^\.\/+/, '').replace(/\/+$/, '');
        if (!norm) continue;
        const hasSlash = norm.includes('/');
        const hasWildcard = norm.includes('*') || norm.includes('?');
        rules.push({
            raw: norm,
            hasSlash,
            regex: hasWildcard ? globToRegExp(norm) : null
        });
    }
    return rules;
}

function isExcluded(relPosixPath, entryName, excludeRules) {
    for (const rule of excludeRules) {
        if (rule.hasSlash) {
            if (rule.regex) {
                if (rule.regex.test(relPosixPath)) return true;
            } else if (relPosixPath === rule.raw || relPosixPath.startsWith(rule.raw + '/')) {
                return true;
            }
        } else {
            if (rule.regex) {
                if (rule.regex.test(entryName) || rule.regex.test(relPosixPath)) return true;
            } else if (entryName === rule.raw || relPosixPath === rule.raw) {
                return true;
            }
        }
    }
    return false;
}

function isSameOrInside(targetAbs, dirAbs) {
    if (!dirAbs) return false;
    const prefix = dirAbs.endsWith(path.sep) ? dirAbs : dirAbs + path.sep;
    return targetAbs === dirAbs || targetAbs.startsWith(prefix);
}

async function collectFilesFromRootFolder(rootAbs, excludeRules, protectedPaths) {
    const stat = await fs.stat(rootAbs);
    if (!stat.isDirectory()) {
        throw new Error(`inputRootFolder가 디렉토리가 아닙니다: ${rootAbs}`);
    }

    const collected = [];

    async function walk(currentDir) {
        const entries = await fs.readdir(currentDir, { withFileTypes: true });
        entries.sort((a, b) => a.name.localeCompare(b.name));

        for (const entry of entries) {
            if (entry.isSymbolicLink()) continue;

            const absPath = path.join(currentDir, entry.name);

            // 출력 파일/출력 폴더 자체는 압축 대상에서 자동 제외
            if (absPath === protectedPaths.outZ85Path || isSameOrInside(absPath, protectedPaths.outDir)) {
                continue;
            }

            const relPosix = toPosixPath(path.relative(rootAbs, absPath));
            if (isExcluded(relPosix, entry.name, excludeRules)) {
                continue;
            }

            if (entry.isDirectory()) {
                await walk(absPath);
            } else if (entry.isFile()) {
                const data = await fs.readFile(absPath);
                collected.push({ name: relPosix, data });
            }
        }
    }

    await walk(rootAbs);
    return collected;
}

// --- 핵심 실행 로직 ---
async function compressAndEncode(config) {
    const inputFiles = Array.isArray(config.inputFiles) ? config.inputFiles : [];
    const inputRootFolder = typeof config.inputRootFolder === 'string' ? config.inputRootFolder.trim() : '';

    if (inputFiles.length === 0 && !inputRootFolder) {
        throw new Error("config.json의 'inputFiles' 또는 'inputRootFolder' 중 하나 이상을 지정해야 합니다.");
    }

    const outZ85Path = path.resolve(__dirname, config.z85FilePath);
    const outDir = config.outputDir ? path.resolve(__dirname, config.outputDir) : null;
    const excludeRules = compileExcludes(config.excludes);
    const files = [];
    const seenNames = new Set();

    function pushUniqueEntry(entry) {
        if (seenNames.has(entry.name)) {
            throw new Error(`중복된 ZIP 엔트리 경로가 존재합니다: ${entry.name}`);
        }
        seenNames.add(entry.name);
        files.push(entry);
    }

    // 1. 개별 파일 입력 처리 (파일명 기준 루트 저장)
    for (const relPath of inputFiles) {
        const absPath = path.resolve(__dirname, relPath);
        const stat = await fs.stat(absPath);
        if (!stat.isFile()) {
            throw new Error(`파일이 존재하지 않거나 디렉토리입니다: ${absPath}`);
        }
        const baseName = path.basename(absPath);
        const relPosix = toPosixPath(relPath);
        if (isExcluded(relPosix, baseName, excludeRules)) {
            continue;
        }
        const data = await fs.readFile(absPath);
        pushUniqueEntry({ name: baseName, data });
    }

    // 2. 루트 폴더 입력 처리 (내부 내용만 상대 경로 유지)
    if (inputRootFolder) {
        const rootAbs = path.resolve(__dirname, inputRootFolder);
        const folderEntries = await collectFilesFromRootFolder(
            rootAbs,
            excludeRules,
            { outZ85Path, outDir }
        );
        for (const entry of folderEntries) {
            pushUniqueEntry(entry);
        }
    }

    if (files.length === 0) {
        throw new Error("압축 대상 파일이 없습니다 (경로 또는 excludes 설정을 확인해 주세요).");
    }

    // 3. ZIP 버퍼 생성 -> Gzip 압축 -> Z85 인코딩
    const zipBuffer = createZipBuffer(files);
    const gzipBuffer = zlib.gzipSync(zipBuffer);
    const z85Text = encodeZ85(gzipBuffer);

    // 결과 파일 저장
    await fs.mkdir(path.dirname(outZ85Path), { recursive: true });
    await fs.writeFile(outZ85Path, z85Text, 'utf8');

    console.log(`✅ [압축 완료] 대상 파일 ${files.length}개 -> ${outZ85Path} (문자 길이: ${z85Text.length})`);
}

async function decodeAndDecompress(config) {
    const inZ85Path = path.resolve(__dirname, config.z85FilePath);
    const outDir = path.resolve(__dirname, config.outputDir);
    const safeOutPrefix = outDir.endsWith(path.sep) ? outDir : outDir + path.sep;

    await fs.rm(outDir, { recursive: true, force: true });

    const z85Text = await fs.readFile(inZ85Path, 'utf8');

    // 1. Z85 디코딩 -> 2. Gzip 해제 -> 3. ZIP 내부 파일 추출
    const gzipBuffer = decodeZ85(z85Text);
    const zipBuffer = zlib.gunzipSync(gzipBuffer);
    const files = extractZipBuffer(zipBuffer);

    await fs.mkdir(outDir, { recursive: true });

    let restoredFiles = 0;
    for (const file of files) {
        // Zip Slip 경로 이탈 방지 (형제 디렉토리 prefix 우회 차단)
        const targetPath = path.resolve(outDir, file.name);
        if (targetPath !== outDir && !targetPath.startsWith(safeOutPrefix)) {
            throw new Error(`잘못된 파일 경로가 포함되어 있습니다: ${file.name}`);
        }

        if (file.name.endsWith('/')) {
            await fs.mkdir(targetPath, { recursive: true });
            continue;
        }

        await fs.mkdir(path.dirname(targetPath), { recursive: true });
        await fs.writeFile(targetPath, file.data);
        restoredFiles++;
        console.log(`   └─ 복원됨: ${targetPath}`);
    }

    console.log(`✅ [해제 완료] 총 ${restoredFiles}개 파일 복원 완료 (${outDir})`);
}

// --- 엔트리포인트 ---
async function main() {
    try {
        // 터미널 인자로 다른 설정 파일명을 주지 않으면 동일 폴더의 config.json 사용
        const configFileName = process.argv[2] || 'z85-codec.config.json';
        const configPath = path.resolve(__dirname, configFileName);
        console.log(configPath);

        const rawConfig = await fs.readFile(configPath, 'utf8');
        const config = JSON.parse(rawConfig);

        if (config.mode === 'compress') {
            await compressAndEncode(config);
        } else if (config.mode === 'decompress') {
            await decodeAndDecompress(config);
        } else {
            throw new Error(`지원하지 않는 mode입니다: '${config.mode}' ('compress' 또는 'decompress' 사용)`);
        }
    } catch (err) {
        console.error(`❌ 오류 발생: ${err.message}`);
        process.exit(1);
    }
}

main();
