#include <jni.h>
#include <android/log.h>
#include <archive.h>
#include <archive_entry.h>

#include <algorithm>
#include <cctype>
#include <cstring>
#include <memory>
#include <string>
#include <vector>

#define LOG_TAG "PanelFlowRar5"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr size_t kReadBlockSize = 64 * 1024;
constexpr size_t kMaxImageEntryBytes = 48 * 1024 * 1024;
constexpr size_t kInitialReserveCap = 4 * 1024 * 1024;

constexpr jint kStatusOk = 0;
constexpr jint kStatusEncrypted = -2;
constexpr jint kStatusNotFound = -3;
constexpr jint kStatusTooLarge = -4;
constexpr jint kStatusIoOrCorrupt = -5;

bool containsAsciiCaseInsensitive(const char* haystack, const char* needle) {
    if (!haystack || !needle || !*needle) return false;
    std::string h(haystack);
    std::string n(needle);
    std::transform(h.begin(), h.end(), h.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    std::transform(n.begin(), n.end(), n.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return h.find(n) != std::string::npos;
}

bool isEncryptionError(struct archive* a, struct archive_entry* entry) {
    if (a && archive_read_has_encrypted_entries(a) > 0) {
        return true;
    }
    if (entry && (archive_entry_is_data_encrypted(entry) || archive_entry_is_metadata_encrypted(entry))) {
        return true;
    }
    if (a) {
        const char* err = archive_error_string(a);
        if (containsAsciiCaseInsensitive(err, "encrypt") ||
            containsAsciiCaseInsensitive(err, "passphrase") ||
            containsAsciiCaseInsensitive(err, "password")) {
            return true;
        }
    }
    return false;
}

bool isSupportedComicImageName(const std::string& rawName) {
    if (rawName.empty()) return false;
    std::string normalized = rawName;
    std::replace(normalized.begin(), normalized.end(), '\\', '/');
    if (normalized.rfind("./", 0) == 0) {
        normalized.erase(0, 2);
    }
    if (normalized.empty() || normalized.back() == '/') return false;
    if (normalized.find("__MACOSX/") != std::string::npos) return false;
    if (normalized[0] == '.') return false;

    const size_t slashPos = normalized.find_last_of('/');
    const std::string leaf = (slashPos == std::string::npos) ? normalized : normalized.substr(slashPos + 1);
    if (leaf.empty() || leaf[0] == '.') return false;
    if (leaf.size() == 9 && containsAsciiCaseInsensitive(leaf.c_str(), "thumbs.db")) return false;

    const size_t dotPos = leaf.find_last_of('.');
    if (dotPos == std::string::npos || dotPos + 1 >= leaf.size()) return false;
    std::string ext = leaf.substr(dotPos + 1);
    std::transform(ext.begin(), ext.end(), ext.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });

    return ext == "jpg" || ext == "jpeg" || ext == "png" || ext == "webp" || ext == "gif";
}

struct ArchiveDeleter {
    void operator()(struct archive* a) const {
        if (a) {
            archive_read_close(a);
            archive_read_free(a);
        }
    }
};

using UniqueArchive = std::unique_ptr<struct archive, ArchiveDeleter>;

UniqueArchive openRar5Archive(const std::string& path, std::string& outError) {
    UniqueArchive a(archive_read_new());
    if (!a) {
        outError = "Failed to allocate libarchive reader.";
        return nullptr;
    }
    archive_read_support_filter_none(a.get());
    if (archive_read_support_format_rar5(a.get()) != ARCHIVE_OK) {
        outError = archive_error_string(a.get()) ? archive_error_string(a.get()) : "Failed to enable RAR5 support.";
        return nullptr;
    }
    if (archive_read_open_filename(a.get(), path.c_str(), kReadBlockSize) != ARCHIVE_OK) {
        outError = archive_error_string(a.get()) ? archive_error_string(a.get()) : "Failed to open RAR5 CBR file.";
        return nullptr;
    }
    return a;
}

/**
 * Keeps one lightweight libarchive stream open per reader session so sequential forward
 * page turns in solid RAR5 archives do not re-decompress earlier pages from scratch,
 * while jumping backwards cleanly reopens from entry 0 with zero disk unpacking.
 */
struct Rar5NativeSession {
    std::string filePath;
    UniqueArchive stream;
    int64_t nextHeaderIndex = 0;

    explicit Rar5NativeSession(std::string path) : filePath(std::move(path)) {}

    bool resetStream(std::string& outError) {
        stream.reset();
        nextHeaderIndex = 0;
        stream = openRar5Archive(filePath, outError);
        return stream != nullptr;
    }
};

jint readEntryBytesInternal(
    struct archive* a,
    struct archive_entry* entry,
    std::vector<uint8_t>& outBytes,
    std::string& outError
) {
    if (isEncryptionError(a, entry)) {
        outError = "Password-protected CBR archives are not supported.";
        return kStatusEncrypted;
    }

    const la_int64_t declaredSize = archive_entry_size_is_set(entry) ? archive_entry_size(entry) : 0;
    if (declaredSize > static_cast<la_int64_t>(kMaxImageEntryBytes)) {
        outError = "Image entry exceeds maximum supported page size.";
        return kStatusTooLarge;
    }

    outBytes.clear();
    if (declaredSize > 0) {
        outBytes.reserve(std::min<size_t>(static_cast<size_t>(declaredSize), kInitialReserveCap));
    }

    uint8_t buffer[kReadBlockSize];
    while (true) {
        const la_ssize_t readLen = archive_read_data(a, buffer, sizeof(buffer));
        if (readLen > 0) {
            if (outBytes.size() + static_cast<size_t>(readLen) > kMaxImageEntryBytes) {
                outBytes.clear();
                outError = "Image entry exceeds maximum supported page size.";
                return kStatusTooLarge;
            }
            outBytes.insert(outBytes.end(), buffer, buffer + readLen);
        } else if (readLen == 0) {
            return kStatusOk;
        } else if (readLen == ARCHIVE_RETRY) {
            continue;
        } else {
            if (isEncryptionError(a, entry)) {
                outError = "Password-protected CBR archives are not supported.";
                return kStatusEncrypted;
            }
            const char* err = archive_error_string(a);
            outError = err ? err : "Failed to decompress RAR5 image page.";
            return kStatusIoOrCorrupt;
        }
    }
}

void throwNativeRar5Exception(JNIEnv* env, jint code, const std::string& message) {
    jclass exClass = env->FindClass("com/example/data/archive/Rar5NativeException");
    if (!exClass) {
        exClass = env->FindClass("java/io/IOException");
        if (exClass) env->ThrowNew(exClass, message.c_str());
        return;
    }
    jmethodID ctor = env->GetMethodID(exClass, "<init>", "(ILjava/lang/String;)V");
    if (!ctor) {
        env->ThrowNew(exClass, message.c_str());
        return;
    }
    jbyteArray msgBytes = env->NewByteArray(static_cast<jsize>(message.size()));
    jstring jMsg = nullptr;
    if (msgBytes && !message.empty()) {
        env->SetByteArrayRegion(msgBytes, 0, static_cast<jsize>(message.size()), reinterpret_cast<const jbyte*>(message.data()));
        jclass strClass = env->FindClass("java/lang/String");
        jmethodID strCtor = env->GetMethodID(strClass, "<init>", "([BLjava/lang/String;)V");
        jstring utf8 = env->NewStringUTF("UTF-8");
        jMsg = static_cast<jstring>(env->NewObject(strClass, strCtor, msgBytes, utf8));
        env->DeleteLocalRef(utf8);
        env->DeleteLocalRef(strClass);
    } else {
        jMsg = env->NewStringUTF("");
    }
    if (msgBytes) env->DeleteLocalRef(msgBytes);

    jthrowable exObj = static_cast<jthrowable>(env->NewObject(exClass, ctor, code, jMsg));
    if (exObj) {
        env->Throw(exObj);
    }
    if (jMsg) env->DeleteLocalRef(jMsg);
    env->DeleteLocalRef(exClass);
}

std::string jbyteArrayToStdString(JNIEnv* env, jbyteArray arr) {
    if (!arr) return {};
    const jsize len = env->GetArrayLength(arr);
    if (len <= 0) return {};
    std::string out(static_cast<size_t>(len), '\0');
    env->GetByteArrayRegion(arr, 0, len, reinterpret_cast<jbyte*>(out.data()));
    return out;
}

jbyteArray stdStringToJByteArray(JNIEnv* env, const std::string& str) {
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(str.size()));
    if (!arr) return nullptr;
    if (!str.empty()) {
        env->SetByteArrayRegion(arr, 0, static_cast<jsize>(str.size()), reinterpret_cast<const jbyte*>(str.data()));
    }
    return arr;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_data_archive_Rar5NativeReader_nativeOpenSession(
    JNIEnv* env,
    jobject /* thiz */,
    jbyteArray jFilePathUtf8,
    jobject jOutEntries
) {
    const std::string filePath = jbyteArrayToStdString(env, jFilePathUtf8);
    if (filePath.empty()) {
        throwNativeRar5Exception(env, kStatusIoOrCorrupt, "Empty RAR5 archive path.");
        return 0L;
    }

    auto session = std::make_unique<Rar5NativeSession>(filePath);
    std::string openError;
    if (!session->resetStream(openError)) {
        throwNativeRar5Exception(env, kStatusIoOrCorrupt, openError);
        return 0L;
    }

    jclass listClass = env->FindClass("java/util/List");
    jmethodID listAddMethod = env->GetMethodID(listClass, "add", "(Ljava/lang/Object;)Z");
    jclass entryClass = env->FindClass("com/example/data/archive/Rar5NativeEntry");
    jmethodID entryCtor = env->GetMethodID(entryClass, "<init>", "([BJI)V");

    struct archive* a = session->stream.get();
    struct archive_entry* entry = nullptr;
    int rawIndex = 0;

    while (true) {
        const int r = archive_read_next_header(a, &entry);
        if (r == ARCHIVE_EOF) {
            break;
        }
        if (r == ARCHIVE_RETRY) {
            continue;
        }
        if (isEncryptionError(a, entry)) {
            throwNativeRar5Exception(env, kStatusEncrypted, "Password-protected CBR archives are not supported.");
            return 0L;
        }
        if (r != ARCHIVE_OK && r != ARCHIVE_WARN) {
            const char* err = archive_error_string(a);
            const std::string msg = err ? err : "Could not read RAR5 archive header.";
            throwNativeRar5Exception(env, kStatusIoOrCorrupt, msg);
            return 0L;
        }

        const char* utf8Name = entry ? archive_entry_pathname_utf8(entry) : nullptr;
        const char* rawName = utf8Name ? utf8Name : (entry ? archive_entry_pathname(entry) : nullptr);
        const std::string entryName = rawName ? std::string(rawName) : std::string();
        const mode_t fileType = entry ? archive_entry_filetype(entry) : 0;
        const bool isRegular = (fileType == 0) || S_ISREG(fileType);

        if (isRegular && isSupportedComicImageName(entryName)) {
            const jlong unpackedSize = (entry && archive_entry_size_is_set(entry))
                ? static_cast<jlong>(archive_entry_size(entry))
                : -1L;
            jbyteArray jNameBytes = stdStringToJByteArray(env, entryName);
            jobject entryObj = env->NewObject(entryClass, entryCtor, jNameBytes, unpackedSize, static_cast<jint>(rawIndex));
            env->CallBooleanMethod(jOutEntries, listAddMethod, entryObj);
            if (jNameBytes) env->DeleteLocalRef(jNameBytes);
            if (entryObj) env->DeleteLocalRef(entryObj);
            if (env->ExceptionCheck()) {
                return 0L;
            }
        }

        const int skipRes = archive_read_data_skip(a);
        if (skipRes != ARCHIVE_OK && skipRes != ARCHIVE_WARN && skipRes != ARCHIVE_EOF) {
            if (isEncryptionError(a, entry)) {
                throwNativeRar5Exception(env, kStatusEncrypted, "Password-protected CBR archives are not supported.");
                return 0L;
            }
        }
        rawIndex++;
    }

    // Reopen stream lazily at index 0 so subsequent forward reads don't start at EOF
    std::string resetErr;
    if (!session->resetStream(resetErr)) {
        throwNativeRar5Exception(env, kStatusIoOrCorrupt, resetErr);
        return 0L;
    }

    env->DeleteLocalRef(listClass);
    env->DeleteLocalRef(entryClass);
    return reinterpret_cast<jlong>(session.release());
}

JNIEXPORT jbyteArray JNICALL
Java_com_example_data_archive_Rar5NativeReader_nativeExtractEntry(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jbyteArray jTargetEntryNameUtf8,
    jint targetRawIndex
) {
    auto* session = reinterpret_cast<Rar5NativeSession*>(handle);
    if (!session) {
        throwNativeRar5Exception(env, kStatusIoOrCorrupt, "RAR5 native session is closed.");
        return nullptr;
    }

    const std::string targetName = jbyteArrayToStdString(env, jTargetEntryNameUtf8);
    if (targetName.empty()) {
        throwNativeRar5Exception(env, kStatusNotFound, "Missing target entry name.");
        return nullptr;
    }

    if (!session->stream || (targetRawIndex >= 0 && session->nextHeaderIndex > targetRawIndex)) {
        std::string resetErr;
        if (!session->resetStream(resetErr)) {
            throwNativeRar5Exception(env, kStatusIoOrCorrupt, resetErr);
            return nullptr;
        }
    }

    std::vector<uint8_t> imageBytes;
    bool retriedFromStart = (session->nextHeaderIndex == 0);

    while (true) {
        struct archive* a = session->stream.get();
        struct archive_entry* entry = nullptr;
        bool found = false;

        while (true) {
            const int r = archive_read_next_header(a, &entry);
            if (r == ARCHIVE_EOF) {
                break;
            }
            if (r == ARCHIVE_RETRY) {
                continue;
            }
            if (isEncryptionError(a, entry)) {
                session->stream.reset();
                session->nextHeaderIndex = 0;
                throwNativeRar5Exception(env, kStatusEncrypted, "Password-protected CBR archives are not supported.");
                return nullptr;
            }
            if (r != ARCHIVE_OK && r != ARCHIVE_WARN) {
                const char* err = archive_error_string(a);
                session->stream.reset();
                session->nextHeaderIndex = 0;
                throwNativeRar5Exception(env, kStatusIoOrCorrupt, err ? err : "Failed while reading RAR5 archive.");
                return nullptr;
            }

            const int64_t currentIndex = session->nextHeaderIndex;
            session->nextHeaderIndex++;

            const char* utf8Name = entry ? archive_entry_pathname_utf8(entry) : nullptr;
            const char* rawName = utf8Name ? utf8Name : (entry ? archive_entry_pathname(entry) : nullptr);
            const std::string entryName = rawName ? std::string(rawName) : std::string();
            const bool matches = (entryName == targetName) &&
                (targetRawIndex < 0 || currentIndex == static_cast<int64_t>(targetRawIndex));

            if (matches) {
                std::string readErr;
                const jint status = readEntryBytesInternal(a, entry, imageBytes, readErr);
                if (status != kStatusOk) {
                    session->stream.reset();
                    session->nextHeaderIndex = 0;
                    throwNativeRar5Exception(env, status, readErr);
                    return nullptr;
                }
                found = true;
                break;
            } else {
                const int skipRes = archive_read_data_skip(a);
                if (skipRes != ARCHIVE_OK && skipRes != ARCHIVE_WARN && skipRes != ARCHIVE_EOF) {
                    if (isEncryptionError(a, entry)) {
                        session->stream.reset();
                        session->nextHeaderIndex = 0;
                        throwNativeRar5Exception(env, kStatusEncrypted, "Password-protected CBR archives are not supported.");
                        return nullptr;
                    }
                    const char* err = archive_error_string(a);
                    session->stream.reset();
                    session->nextHeaderIndex = 0;
                    throwNativeRar5Exception(env, kStatusIoOrCorrupt, err ? err : "Failed skipping RAR5 archive entry.");
                    return nullptr;
                }
            }
        }

        if (found) {
            break;
        }
        if (retriedFromStart) {
            throwNativeRar5Exception(env, kStatusNotFound, "Missing page entry: " + targetName);
            return nullptr;
        }
        std::string resetErr;
        if (!session->resetStream(resetErr)) {
            throwNativeRar5Exception(env, kStatusIoOrCorrupt, resetErr);
            return nullptr;
        }
        retriedFromStart = true;
    }

    jbyteArray result = stdStringToJByteArray(
        env,
        std::string(reinterpret_cast<const char*>(imageBytes.data()), imageBytes.size())
    );
    if (!result) {
        throwNativeRar5Exception(env, kStatusTooLarge, "Out of memory allocating page buffer.");
        return nullptr;
    }
    return result;
}

JNIEXPORT void JNICALL
Java_com_example_data_archive_Rar5NativeReader_nativeCloseSession(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* session = reinterpret_cast<Rar5NativeSession*>(handle);
    delete session;
}

} // extern "C"
