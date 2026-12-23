#include <jni.h>
#include <rime_api.h>

#include <cstring>
#include <string>

namespace {
RimeApi* api = nullptr;
RimeSessionId session = 0;

std::string ascii(JNIEnv* env, jstring value) {
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

void close_engine() {
    if (!api) return;
    if (session) api->destroy_session(session);
    session = 0;
    api->finalize();
    api = nullptr;
}

bool prepare(const std::string& code, bool private_mode) {
    if (!session || code.empty()) return false;
    api->clear_composition(session);
    api->set_option(session, "private_mode", private_mode);
    return api->set_input(session, code.c_str());
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_ciallo_ime_input_RimeEngine_nativeOpen(
    JNIEnv* env, jobject, jstring shared_path, jstring user_path
) {
    close_engine();
    try {
        auto shared = ascii(env, shared_path);
        auto user = ascii(env, user_path);
        RIME_STRUCT(RimeTraits, traits);
        traits.shared_data_dir = shared.c_str();
        traits.user_data_dir = user.c_str();
        traits.distribution_name = "Ciallo IME";
        traits.distribution_code_name = "ciallo";
        traits.distribution_version = "1.1.0";
        traits.app_name = "rime.ciallo";
        api = rime_get_api();
        api->setup(&traits);
        api->initialize(&traits);
        api->deployer_initialize(&traits);
        const auto schema = shared + "/luna_pinyin_simp.schema.yaml";
        if (api->deploy_config_file("default.yaml", "config_version") &&
            api->deploy_schema(schema.c_str())) {
            session = api->create_session();
            if (session && api->select_schema(session, "luna_pinyin_simp")) {
                api->set_option(session, "zh_hans", True);
                return JNI_TRUE;
            }
        }
    } catch (...) {
        // The Kotlin engine remains available if deployment fails.
    }
    close_engine();
    return JNI_FALSE;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_ciallo_ime_input_RimeEngine_nativeCandidates(JNIEnv* env, jobject, jstring input) {
    std::string rows;
    RimeCandidateListIterator iterator{};
    try {
        if (prepare(ascii(env, input), true) && api->candidate_list_begin(session, &iterator)) {
            while (iterator.index < 39 && api->candidate_list_next(&iterator)) {
                api->highlight_candidate(session, iterator.index);
                RIME_STRUCT(RimeCandidatePreview, preview);
                if (!api->get_candidate_preview(session, &preview)) continue;
                const char* word = iterator.candidate.text;
                const char* remaining = preview.text_after_selection;
                if (word && *word && !std::strpbrk(word, "\t\r\n")) {
                    rows.append(word).append("\t").append(remaining ? remaining : "").append("\n");
                }
                api->free_candidate_preview(&preview);
            }
        }
    } catch (...) {
        rows.clear();
    }
    if (iterator.ptr) api->candidate_list_end(&iterator);
    if (session) api->clear_composition(session);
    // JNI's NewStringUTF expects modified UTF-8. Pass standard UTF-8 as bytes,
    // including any supplementary-plane Chinese characters.
    auto result = env->NewByteArray(static_cast<jsize>(rows.size()));
    if (result && !rows.empty()) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(rows.size()),
                               reinterpret_cast<const jbyte*>(rows.data()));
    }
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_ciallo_ime_input_RimeEngine_nativeLearn(
    JNIEnv* env, jobject, jstring input, jbyteArray selected
) {
    RimeCandidateListIterator iterator{};
    try {
        auto length = env->GetArrayLength(selected);
        std::string word(length, '\0');
        env->GetByteArrayRegion(selected, 0, length, reinterpret_cast<jbyte*>(word.data()));
        int index = -1;
        if (prepare(ascii(env, input), true) && api->candidate_list_begin(session, &iterator)) {
            while (iterator.index < 39 && api->candidate_list_next(&iterator)) {
                if (word != iterator.candidate.text) continue;
                api->highlight_candidate(session, iterator.index);
                RIME_STRUCT(RimeCandidatePreview, preview);
                if (!api->get_candidate_preview(session, &preview)) continue;
                const bool full = !preview.text_after_selection || !*preview.text_after_selection;
                api->free_candidate_preview(&preview);
                if (full) {
                    index = iterator.index;
                    break;
                }
            }
        }
        if (iterator.ptr) api->candidate_list_end(&iterator);
        if (index >= 0) {
            api->set_option(session, "private_mode", False);
            api->select_candidate(session, index);
            api->commit_composition(session);
            RIME_STRUCT(RimeCommit, commit);
            if (api->get_commit(session, &commit)) api->free_commit(&commit);
            // An unhandled, non-text key flushes the user-dictionary transaction.
            api->process_key(session, 0xffe0, 0);  // X11 F35
        }
    } catch (...) {
        if (iterator.ptr) api->candidate_list_end(&iterator);
    }
    if (session) api->clear_composition(session);
}

extern "C" JNIEXPORT void JNICALL
Java_com_ciallo_ime_input_RimeEngine_nativeClose(JNIEnv*, jobject) {
    close_engine();
}
