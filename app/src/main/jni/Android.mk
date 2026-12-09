LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := cactus_prebuilt
LOCAL_SRC_FILES := ../../android-arm64/libcactus.a
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/../../android-arm64
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := needle_jni
LOCAL_SRC_FILES := needle_jni.c stl_link.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/../../android-arm64
LOCAL_STATIC_LIBRARIES := cactus_prebuilt
LOCAL_LDLIBS := -llog -landroid -lm
LOCAL_LDFLAGS += -Wl,-z,max-page-size=16384
include $(BUILD_SHARED_LIBRARY)
