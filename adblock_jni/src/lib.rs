use std::sync::OnceLock;
use adblock::lists::{FilterSet, ParseOptions};
use adblock::request::Request;
use adblock::Engine;
use jni::objects::{JClass, JString};
use jni::sys::jboolean;
use jni::JNIEnv;

static ENGINE: OnceLock<Engine> = OnceLock::new();

#[no_mangle]
pub extern "system" fn Java_com_example_youtube_AdblockEngine_initEngine(
    mut env: JNIEnv,
    _class: JClass,
    rules: JString,
) {
    let rules_str: String = match env.get_string(&rules) {
        Ok(s) => s.into(),
        Err(_) => return,
    };

    let mut filter_set = FilterSet::new(false);
    filter_set.add_filters(rules_str.lines(), ParseOptions::default());

    let engine = Engine::from_filter_set(filter_set, true);
    let _ = ENGINE.set(engine);
}

#[no_mangle]
pub extern "system" fn Java_com_example_youtube_AdblockEngine_shouldBlock(
    mut env: JNIEnv,
    _class: JClass,
    url: JString,
    source_url: JString,
    request_type: JString,
) -> jboolean {
    let Some(engine) = ENGINE.get() else {
        return 0;
    };

    let url_str: String = match env.get_string(&url) {
        Ok(s) => s.into(),
        Err(_) => return 0,
    };
    let source_str: String = match env.get_string(&source_url) {
        Ok(s) => s.into(),
        Err(_) => String::new(),
    };
    let type_str: String = match env.get_string(&request_type) {
        Ok(s) => s.into(),
        Err(_) => "other".to_string(),
    };

    match Request::new(&url_str, &source_str, &type_str) {
        Ok(req) => {
            let result = engine.check_network_request(&req);
            if result.matched { 1 } else { 0 }
        }
        Err(_) => 0,
    }
}