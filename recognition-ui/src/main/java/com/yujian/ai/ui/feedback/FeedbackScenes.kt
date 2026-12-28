package com.yujian.ai.ui.feedback

import com.yujian.ai.recognition.ui.R

data class FeedbackScene(
    val number: Int, val key: String, val group: String, val type: String, val role: String,
    val title: Int, val detail: Int, val primary: Int, val secondary: Int,
) {
    val pageOnly get() = role == "RESULT_OWNS"
    val available get() = title != 0
    val priority get() = when (type) {
        "confirm", "consent", "sheet" -> 3
        "hint", "ok" -> 1
        else -> 2
    }
}

object FeedbackScenes {
    val all = listOf(
        FeedbackScene(1, "unsaved", "结果与保存", "confirm", "VERIFY_AND_WIRE", R.string.rf_1_head, R.string.rf_1_body, R.string.rf_1_yes, R.string.rf_1_no),
        FeedbackScene(2, "fail", "结果与保存", "save", "VERIFY_AND_WIRE", R.string.rf_2_head, 0, R.string.rf_2_yes, 0),
        FeedbackScene(3, "back", "结果与保存", "confirm", "VERIFY_AND_WIRE", R.string.rf_3_head, R.string.rf_3_body, R.string.rf_3_yes, R.string.rf_3_no),
        FeedbackScene(4, "retake", "结果与保存", "confirm", "VERIFY_AND_WIRE", R.string.rf_4_head, R.string.rf_4_body, R.string.rf_4_yes, R.string.rf_4_no),
        FeedbackScene(5, "verifySave", "结果与保存", "bar", "ADD_IF_SUPPORTED", R.string.rf_5_head, R.string.rf_5_body, R.string.rf_5_yes, 0),
        FeedbackScene(6, "saving", "结果与保存", "progress", "VERIFY_AND_WIRE", R.string.rf_6_head, 0, 0, 0),
        FeedbackScene(7, "expired", "结果与保存", "bar", "VERIFY_AND_WIRE", R.string.rf_7_head, R.string.rf_7_body, R.string.rf_7_yes, 0),
        FeedbackScene(8, "badData", "结果与保存", "bar", "VERIFY_AND_WIRE", R.string.rf_8_head, R.string.rf_8_body, R.string.rf_8_yes, 0),
        FeedbackScene(9, "length", "结果与保存", "input", "VERIFY_AND_WIRE", R.string.rf_9_head, R.string.rf_9_body, R.string.rf_9_yes, R.string.rf_9_no),
        FeedbackScene(10, "weight", "结果与保存", "input", "VERIFY_AND_WIRE", R.string.rf_10_head, R.string.rf_10_body, R.string.rf_10_yes, R.string.rf_10_no),
        FeedbackScene(11, "time", "结果与保存", "bar", "VERIFY_AND_WIRE", R.string.rf_11_head, R.string.rf_11_body, R.string.rf_11_yes, 0),
        FeedbackScene(12, "speech", "结果与保存", "hint", "VERIFY_AND_WIRE", R.string.rf_12_head, 0, 0, 0),
        FeedbackScene(13, "noteLimit", "结果与保存", "hint", "ADD_IF_SUPPORTED", R.string.rf_13_head, 0, 0, 0),
        FeedbackScene(14, "camera", "拍照与识别", "bar", "VERIFY_AND_WIRE", R.string.rf_14_head, R.string.rf_14_body, R.string.rf_14_yes, 0),
        FeedbackScene(15, "cameraSet", "拍照与识别", "bar", "VERIFY_AND_WIRE", R.string.rf_15_head, R.string.rf_15_body, R.string.rf_15_yes, 0),
        FeedbackScene(16, "cameraFail", "拍照与识别", "bar", "VERIFY_AND_WIRE", R.string.rf_16_head, R.string.rf_16_body, R.string.rf_16_yes, 0),
        FeedbackScene(17, "cameraWait", "拍照与识别", "hint", "VERIFY_AND_WIRE", R.string.rf_17_head, 0, 0, 0),
        FeedbackScene(18, "shootFail", "拍照与识别", "bar", "VERIFY_AND_WIRE", R.string.rf_18_head, R.string.rf_18_body, R.string.rf_18_yes, 0),
        FeedbackScene(19, "lostPhoto", "拍照与识别", "bar", "VERIFY_AND_WIRE", R.string.rf_19_head, R.string.rf_19_body, R.string.rf_19_yes, 0),
        FeedbackScene(20, "badPhoto", "拍照与识别", "bar", "VERIFY_AND_WIRE", R.string.rf_20_head, R.string.rf_20_body, R.string.rf_20_yes, 0),
        FeedbackScene(21, "slow", "拍照与识别", "wait", "VERIFY_AND_WIRE", R.string.rf_21_head, 0, 0, 0),
        FeedbackScene(22, "slowAction", "拍照与识别", "wait", "VERIFY_AND_WIRE", R.string.rf_22_head, 0, R.string.rf_22_yes, R.string.rf_22_no),
        FeedbackScene(23, "stopped", "拍照与识别", "wait", "VERIFY_AND_WIRE", R.string.rf_23_head, 0, R.string.rf_23_yes, R.string.rf_23_no),
        FeedbackScene(24, "interrupted", "拍照与识别", "bar", "VERIFY_AND_WIRE", R.string.rf_24_head, R.string.rf_24_body, R.string.rf_24_yes, R.string.rf_24_no),
        FeedbackScene(25, "noFish", "拍照与识别", "result", "RESULT_OWNS", R.string.rf_25_head, R.string.rf_25_body, R.string.rf_25_yes, R.string.rf_25_no),
        FeedbackScene(26, "blurPhoto", "拍照与识别", "result", "RESULT_OWNS", R.string.rf_26_head, R.string.rf_26_body, R.string.rf_26_yes, R.string.rf_26_no),
        FeedbackScene(27, "guess", "拍照与识别", "species", "RESULT_OWNS", R.string.rf_27_head, R.string.rf_27_body, R.string.rf_27_yes, 0),
        FeedbackScene(28, "low", "拍照与识别", "result", "RESULT_OWNS", R.string.rf_28_head, R.string.rf_28_body, R.string.rf_28_yes, R.string.rf_28_no),
        FeedbackScene(29, "speciesNone", "拍照与识别", "bar", "VERIFY_AND_WIRE", R.string.rf_29_head, R.string.rf_29_body, R.string.rf_29_yes, 0),
        FeedbackScene(30, "fishImage", "拍照与识别", "hint", "VERIFY_AND_WIRE", R.string.rf_30_head, 0, 0, 0),
        FeedbackScene(31, "gps", "钓获地点", "invite", "KEEP_FROZEN", R.string.rf_31_head, R.string.rf_31_body, R.string.rf_31_yes, R.string.rf_31_no),
        FeedbackScene(32, "fixed", "钓获地点", "ok", "KEEP_FROZEN", R.string.rf_32_head, 0, 0, 0),
        FeedbackScene(33, "refuse", "钓获地点", "bar", "VERIFY_AND_WIRE", R.string.rf_33_head, R.string.rf_33_body, R.string.rf_33_yes, 0),
        FeedbackScene(34, "gpsFail", "钓获地点", "bar", "VERIFY_AND_WIRE", R.string.rf_34_head, R.string.rf_34_body, R.string.rf_34_yes, 0),
        FeedbackScene(35, "searchFail", "钓获地点", "place", "VERIFY_AND_WIRE", R.string.rf_35_head, R.string.rf_35_body, R.string.rf_35_yes, R.string.rf_35_no),
        FeedbackScene(36, "noPlace", "钓获地点", "place", "VERIFY_AND_WIRE", R.string.rf_36_head, R.string.rf_36_body, R.string.rf_36_yes, R.string.rf_36_no),
        FeedbackScene(37, "noRecent", "钓获地点", "place", "VERIFY_AND_WIRE", R.string.rf_37_head, R.string.rf_37_body, R.string.rf_37_yes, R.string.rf_37_no),
        FeedbackScene(38, "locationEdit", "钓获地点", "input", "VERIFY_AND_WIRE", R.string.rf_38_head, R.string.rf_38_body, R.string.rf_38_yes, R.string.rf_38_no),
        FeedbackScene(39, "placeLimit", "钓获地点", "hint", "ADD_IF_SUPPORTED", R.string.rf_39_head, 0, 0, 0),
        FeedbackScene(40, "discardEdit", "详情与影像", "confirm", "VERIFY_AND_WIRE", R.string.rf_40_head, R.string.rf_40_body, R.string.rf_40_yes, R.string.rf_40_no),
        FeedbackScene(41, "editFail", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_41_head, R.string.rf_41_body, R.string.rf_41_yes, 0),
        FeedbackScene(42, "editNumber", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_42_head, R.string.rf_42_body, R.string.rf_42_yes, 0),
        FeedbackScene(43, "editTime", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_43_head, 0, R.string.rf_43_yes, 0),
        FeedbackScene(44, "editSpeech", "详情与影像", "hint", "HIDE_UNAVAILABLE", 0, 0, 0, 0),
        FeedbackScene(45, "editLocation", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_45_head, 0, R.string.rf_45_yes, 0),
        FeedbackScene(46, "editStory", "详情与影像", "bar", "KEEP_FROZEN", R.string.rf_46_head, R.string.rf_46_body, 0, 0),
        FeedbackScene(47, "editRange", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_47_head, 0, R.string.rf_47_yes, 0),
        FeedbackScene(48, "removePhoto", "详情与影像", "confirm", "VERIFY_AND_WIRE", R.string.rf_48_head, R.string.rf_48_body, R.string.rf_48_yes, R.string.rf_48_no),
        FeedbackScene(49, "removeVideo", "详情与影像", "confirm", "VERIFY_AND_WIRE", R.string.rf_49_head, R.string.rf_49_body, R.string.rf_49_yes, R.string.rf_49_no),
        FeedbackScene(50, "removeFail", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_50_head, 0, R.string.rf_50_yes, 0),
        FeedbackScene(51, "removed", "详情与影像", "ok", "ADD_IF_SUPPORTED", R.string.rf_51_head, 0, 0, 0),
        FeedbackScene(52, "album", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_52_head, R.string.rf_52_body, R.string.rf_52_yes, 0),
        FeedbackScene(53, "partial", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_53_head, R.string.rf_53_body, R.string.rf_53_yes, 0),
        FeedbackScene(54, "failedAll", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_54_head, 0, R.string.rf_54_yes, 0),
        FeedbackScene(55, "previewFail", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_55_head, 0, R.string.rf_55_yes, 0),
        FeedbackScene(56, "cameraMem", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_56_head, R.string.rf_56_body, R.string.rf_56_yes, 0),
        FeedbackScene(57, "cameraMemFail", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_57_head, 0, R.string.rf_57_yes, 0),
        FeedbackScene(58, "silent", "详情与影像", "hint", "VERIFY_AND_WIRE", R.string.rf_58_head, 0, 0, 0),
        FeedbackScene(59, "shootMem", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_59_head, 0, R.string.rf_59_yes, 0),
        FeedbackScene(60, "saveMem", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_60_head, 0, R.string.rf_60_yes, 0),
        FeedbackScene(61, "videoStart", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_61_head, 0, R.string.rf_61_yes, 0),
        FeedbackScene(62, "videoSave", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_62_head, 0, R.string.rf_62_yes, 0),
        FeedbackScene(63, "addFail", "详情与影像", "bar", "VERIFY_AND_WIRE", R.string.rf_63_head, R.string.rf_63_body, R.string.rf_63_yes, 0),
        FeedbackScene(64, "addPreview", "详情与影像", "preview", "VERIFY_AND_WIRE", R.string.rf_64_head, R.string.rf_64_body, R.string.rf_64_yes, R.string.rf_64_no),
        FeedbackScene(65, "dropPreview", "详情与影像", "confirm", "ADD_IF_SUPPORTED", R.string.rf_65_head, R.string.rf_65_body, R.string.rf_65_yes, R.string.rf_65_no),
        FeedbackScene(66, "shareFail", "详情与影像", "hint", "VERIFY_AND_WIRE", R.string.rf_66_head, 0, 0, 0),
        FeedbackScene(67, "bookMissing", "详情与影像", "hint", "VERIFY_AND_WIRE", R.string.rf_67_head, 0, 0, 0),
        FeedbackScene(68, "first", "首次保存与同步", "first", "KEEP_FROZEN", R.string.rf_68_head, R.string.rf_68_body, R.string.rf_68_yes, R.string.rf_68_no),
        FeedbackScene(69, "saved", "首次保存与同步", "ok", "VERIFY_AND_WIRE", R.string.rf_69_head, 0, 0, 0),
        FeedbackScene(70, "local", "首次保存与同步", "bar", "VERIFY_AND_WIRE", R.string.rf_70_head, R.string.rf_70_body, R.string.rf_70_yes, 0),
        FeedbackScene(71, "syncing", "首次保存与同步", "bar", "VERIFY_AND_WIRE", R.string.rf_71_head, 0, 0, 0),
        FeedbackScene(72, "synced", "首次保存与同步", "ok", "VERIFY_AND_WIRE", R.string.rf_72_head, 0, 0, 0),
        FeedbackScene(73, "syncFail", "首次保存与同步", "bar", "VERIFY_AND_WIRE", R.string.rf_73_head, R.string.rf_73_body, R.string.rf_73_yes, 0),
        FeedbackScene(74, "syncUnknown", "首次保存与同步", "bar", "VERIFY_AND_WIRE", R.string.rf_74_head, R.string.rf_74_body, R.string.rf_74_yes, 0),
        FeedbackScene(75, "homeLoad", "首次保存与同步", "bar", "VERIFY_AND_WIRE", R.string.rf_75_head, 0, R.string.rf_75_yes, 0),
        FeedbackScene(76, "badLogin", "登录与注册", "auth", "VERIFY_AND_WIRE", R.string.rf_76_head, 0, R.string.rf_76_yes, 0),
        FeedbackScene(77, "missingName", "登录与注册", "field", "VERIFY_AND_WIRE", R.string.rf_77_head, 0, 0, 0),
        FeedbackScene(78, "username", "登录与注册", "field", "VERIFY_AND_WIRE", R.string.rf_78_head, 0, 0, 0),
        FeedbackScene(79, "missingPwd", "登录与注册", "field", "VERIFY_AND_WIRE", R.string.rf_79_head, 0, 0, 0),
        FeedbackScene(80, "taken", "登录与注册", "auth", "VERIFY_AND_WIRE", R.string.rf_80_head, R.string.rf_80_body, R.string.rf_80_yes, R.string.rf_80_no),
        FeedbackScene(81, "newPwd", "登录与注册", "field", "VERIFY_AND_WIRE", R.string.rf_81_head, 0, 0, 0),
        FeedbackScene(82, "nickCreate", "登录与注册", "field", "VERIFY_AND_WIRE", R.string.rf_82_head, 0, 0, 0),
        FeedbackScene(83, "terms", "登录与注册", "auth", "VERIFY_AND_WIRE", R.string.rf_83_head, R.string.rf_83_body, R.string.rf_83_yes, 0),
        FeedbackScene(84, "created", "登录与注册", "auth", "VERIFY_AND_WIRE", R.string.rf_84_head, R.string.rf_84_body, R.string.rf_84_yes, 0),
        FeedbackScene(85, "form", "登录与注册", "auth", "VERIFY_AND_WIRE", R.string.rf_85_head, 0, R.string.rf_85_yes, 0),
        FeedbackScene(86, "network", "登录与注册", "auth", "VERIFY_AND_WIRE", R.string.rf_86_head, R.string.rf_86_body, R.string.rf_86_yes, 0),
        FeedbackScene(87, "limit", "登录与注册", "hint", "VERIFY_AND_WIRE", R.string.rf_87_head, 0, 0, 0),
        FeedbackScene(88, "service", "登录与注册", "auth", "VERIFY_AND_WIRE", R.string.rf_88_head, R.string.rf_88_body, R.string.rf_88_yes, 0),
        FeedbackScene(89, "timeout", "登录与注册", "auth", "VERIFY_AND_WIRE", R.string.rf_89_head, R.string.rf_89_body, R.string.rf_89_yes, 0),
        FeedbackScene(90, "forgot", "登录与注册", "hint", "HIDE_UNAVAILABLE", 0, 0, 0, 0),
        FeedbackScene(91, "profile", "资料与安全", "confirm", "VERIFY_AND_WIRE", R.string.rf_91_head, R.string.rf_91_body, R.string.rf_91_yes, R.string.rf_91_no),
        FeedbackScene(92, "nicknameBlank", "资料与安全", "field", "VERIFY_AND_WIRE", R.string.rf_92_head, 0, 0, 0),
        FeedbackScene(93, "nicknameLong", "资料与安全", "field", "VERIFY_AND_WIRE", R.string.rf_93_head, 0, 0, 0),
        FeedbackScene(94, "profileDone", "资料与安全", "ok", "VERIFY_AND_WIRE", R.string.rf_94_head, 0, 0, 0),
        FeedbackScene(95, "nicknameFail", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_95_head, 0, R.string.rf_95_yes, 0),
        FeedbackScene(96, "faceFail", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_96_head, R.string.rf_96_body, R.string.rf_96_yes, 0),
        FeedbackScene(97, "faceOnly", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_97_head, R.string.rf_97_body, R.string.rf_97_yes, 0),
        FeedbackScene(98, "nameOnly", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_98_head, R.string.rf_98_body, R.string.rf_98_yes, 0),
        FeedbackScene(99, "avatarAsk", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_99_head, R.string.rf_99_body, R.string.rf_99_yes, 0),
        FeedbackScene(100, "avatarCamera", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_100_head, 0, R.string.rf_100_yes, 0),
        FeedbackScene(101, "avatarAlbum", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_101_head, 0, R.string.rf_101_yes, 0),
        FeedbackScene(102, "avatarRead", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_102_head, 0, R.string.rf_102_yes, 0),
        FeedbackScene(103, "avatarSave", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_103_head, 0, R.string.rf_103_yes, 0),
        FeedbackScene(104, "avatarPreview", "资料与安全", "hint", "VERIFY_AND_WIRE", R.string.rf_104_head, 0, 0, 0),
        FeedbackScene(105, "logout", "资料与安全", "confirm", "VERIFY_AND_WIRE", R.string.rf_105_head, R.string.rf_105_body, R.string.rf_105_yes, R.string.rf_105_no),
        FeedbackScene(106, "needOld", "资料与安全", "field", "VERIFY_AND_WIRE", R.string.rf_106_head, 0, 0, 0),
        FeedbackScene(107, "incorrectOld", "资料与安全", "field", "VERIFY_AND_WIRE", R.string.rf_107_head, 0, 0, 0),
        FeedbackScene(108, "pwdSize", "资料与安全", "field", "VERIFY_AND_WIRE", R.string.rf_108_head, 0, 0, 0),
        FeedbackScene(109, "passwordMatch", "资料与安全", "field", "VERIFY_AND_WIRE", R.string.rf_109_head, 0, 0, 0),
        FeedbackScene(110, "samePwd", "资料与安全", "field", "VERIFY_AND_WIRE", R.string.rf_110_head, 0, 0, 0),
        FeedbackScene(111, "changed", "资料与安全", "ok", "VERIFY_AND_WIRE", R.string.rf_111_head, 0, 0, 0),
        FeedbackScene(112, "pwdFail", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_112_head, 0, R.string.rf_112_yes, 0),
        FeedbackScene(113, "loginAgain", "资料与安全", "bar", "VERIFY_AND_WIRE", R.string.rf_113_head, 0, R.string.rf_113_yes, 0),
        FeedbackScene(114, "mail", "资料与安全", "hint", "HIDE_UNAVAILABLE", 0, 0, 0, 0),
        FeedbackScene(115, "cancelAccount", "资料与安全", "hint", "HIDE_UNAVAILABLE", 0, 0, 0, 0),
        FeedbackScene(116, "locStatus", "隐私与授权", "sheet", "VERIFY_AND_WIRE", R.string.rf_116_head, R.string.rf_116_body, R.string.rf_116_yes, R.string.rf_116_no),
        FeedbackScene(117, "locOn", "隐私与授权", "sheet", "KEEP_FROZEN", R.string.rf_117_head, R.string.rf_117_body, R.string.rf_117_yes, R.string.rf_117_no),
        FeedbackScene(118, "locSettingsFail", "隐私与授权", "hint", "VERIFY_AND_WIRE", R.string.rf_118_head, 0, 0, 0),
        FeedbackScene(119, "correct", "隐私与授权", "consent", "VERIFY_AND_WIRE", R.string.rf_119_head, R.string.rf_119_body, R.string.rf_119_yes, R.string.rf_119_no),
        FeedbackScene(120, "consentOn", "隐私与授权", "consent", "VERIFY_AND_WIRE", R.string.rf_120_head, R.string.rf_120_body, R.string.rf_120_yes, R.string.rf_120_no),
        FeedbackScene(121, "consentOff", "隐私与授权", "consent", "VERIFY_AND_WIRE", R.string.rf_121_head, R.string.rf_121_body, R.string.rf_121_yes, R.string.rf_121_no),
        FeedbackScene(122, "privacyLoading", "隐私与授权", "progress", "VERIFY_AND_WIRE", R.string.rf_122_head, 0, 0, 0),
        FeedbackScene(123, "privacyRead", "隐私与授权", "bar", "VERIFY_AND_WIRE", R.string.rf_123_head, 0, R.string.rf_123_yes, 0),
        FeedbackScene(124, "privacyFail", "隐私与授权", "bar", "VERIFY_AND_WIRE", R.string.rf_124_head, 0, R.string.rf_124_yes, 0),
        FeedbackScene(125, "privacyUnverified", "隐私与授权", "bar", "VERIFY_AND_WIRE", R.string.rf_125_head, 0, R.string.rf_125_yes, 0),
        FeedbackScene(126, "privacyNotOn", "隐私与授权", "bar", "VERIFY_AND_WIRE", R.string.rf_126_head, 0, R.string.rf_126_yes, 0),
        FeedbackScene(127, "privacyOffline", "隐私与授权", "bar", "VERIFY_AND_WIRE", R.string.rf_127_head, R.string.rf_127_body, 0, 0),
        FeedbackScene(128, "privacySession", "隐私与授权", "bar", "VERIFY_AND_WIRE", R.string.rf_128_head, 0, R.string.rf_128_yes, 0),
        FeedbackScene(129, "catchLoad", "鱼获与筛选", "empty", "VERIFY_AND_WIRE", R.string.rf_129_head, R.string.rf_129_body, R.string.rf_129_yes, 0),
        FeedbackScene(130, "emptyCatch", "鱼获与筛选", "empty", "VERIFY_AND_WIRE", R.string.rf_130_head, R.string.rf_130_body, R.string.rf_130_yes, 0),
        FeedbackScene(131, "searchEmpty", "鱼获与筛选", "empty", "VERIFY_AND_WIRE", R.string.rf_131_head, R.string.rf_131_body, R.string.rf_131_yes, 0),
        FeedbackScene(132, "filterEmpty", "鱼获与筛选", "empty", "VERIFY_AND_WIRE", R.string.rf_132_head, R.string.rf_132_body, R.string.rf_132_yes, R.string.rf_132_no),
        FeedbackScene(133, "singleMissing", "鱼获与筛选", "empty", "VERIFY_AND_WIRE", R.string.rf_133_head, R.string.rf_133_body, R.string.rf_133_yes, 0),
        FeedbackScene(134, "detailRetry", "鱼获与筛选", "bar", "VERIFY_AND_WIRE", R.string.rf_134_head, 0, R.string.rf_134_yes, 0),
        FeedbackScene(135, "photoGesture", "鱼获与筛选", "hint", "VERIFY_AND_WIRE", R.string.rf_135_head, 0, 0, 0),
        FeedbackScene(136, "noMatch", "鱼获与筛选", "filter", "VERIFY_AND_WIRE", R.string.rf_136_head, R.string.rf_136_body, R.string.rf_136_yes, 0),
        FeedbackScene(137, "range", "鱼获与筛选", "filter", "VERIFY_AND_WIRE", R.string.rf_137_head, 0, 0, 0),
        FeedbackScene(138, "min", "鱼获与筛选", "filter", "VERIFY_AND_WIRE", R.string.rf_138_head, 0, 0, 0),
        FeedbackScene(139, "max", "鱼获与筛选", "filter", "VERIFY_AND_WIRE", R.string.rf_139_head, 0, 0, 0),
        FeedbackScene(140, "dateEnd", "鱼获与筛选", "filter", "VERIFY_AND_WIRE", R.string.rf_140_head, 0, 0, 0),
        FeedbackScene(141, "dateRange", "鱼获与筛选", "filter", "VERIFY_AND_WIRE", R.string.rf_141_head, 0, 0, 0),
        FeedbackScene(142, "dateFuture", "鱼获与筛选", "filter", "VERIFY_AND_WIRE", R.string.rf_142_head, 0, 0, 0),
        FeedbackScene(143, "filterClear", "鱼获与筛选", "ok", "ADD_IF_SUPPORTED", R.string.rf_143_head, 0, 0, 0),
        FeedbackScene(144, "calendarScope", "日历与手账", "bar", "VERIFY_AND_WIRE", R.string.rf_144_head, R.string.rf_144_body, R.string.rf_144_yes, 0),
        FeedbackScene(145, "calendarDay", "日历与手账", "hint", "VERIFY_AND_WIRE", R.string.rf_145_head, 0, 0, 0),
        FeedbackScene(146, "calendarMonth", "日历与手账", "hint", "VERIFY_AND_WIRE", R.string.rf_146_head, 0, 0, 0),
        FeedbackScene(147, "calendarYear", "日历与手账", "hint", "VERIFY_AND_WIRE", R.string.rf_147_head, 0, 0, 0),
        FeedbackScene(148, "calendarUnknown", "日历与手账", "hint", "VERIFY_AND_WIRE", R.string.rf_148_head, 0, 0, 0),
        FeedbackScene(149, "journal", "日历与手账", "hint", "VERIFY_AND_WIRE", R.string.rf_149_head, 0, 0, 0),
        FeedbackScene(150, "offline", "鱼鉴与生成", "bar", "VERIFY_AND_WIRE", R.string.rf_150_head, R.string.rf_150_body, R.string.rf_150_yes, 0),
        FeedbackScene(151, "guideLoad", "鱼鉴与生成", "bar", "VERIFY_AND_WIRE", R.string.rf_151_head, 0, R.string.rf_151_yes, 0),
        FeedbackScene(152, "guideNo", "鱼鉴与生成", "hint", "VERIFY_AND_WIRE", R.string.rf_152_head, 0, 0, 0),
        FeedbackScene(153, "guideCover", "鱼鉴与生成", "hint", "VERIFY_AND_WIRE", R.string.rf_153_head, 0, 0, 0),
        FeedbackScene(154, "knowledge", "鱼鉴与生成", "bar", "VERIFY_AND_WIRE", R.string.rf_154_head, 0, R.string.rf_154_yes, 0),
        FeedbackScene(155, "unpublished", "鱼鉴与生成", "hint", "VERIFY_AND_WIRE", R.string.rf_155_head, 0, 0, 0),
        FeedbackScene(156, "bookDetails", "鱼鉴与生成", "hint", "VERIFY_AND_WIRE", R.string.rf_156_head, 0, 0, 0),
        FeedbackScene(157, "generateAuth", "鱼鉴与生成", "bar", "CONDITIONAL", 0, 0, 0, 0),
        FeedbackScene(158, "generating", "鱼鉴与生成", "bar", "CONDITIONAL", 0, 0, 0, 0),
        FeedbackScene(159, "generateFail", "鱼鉴与生成", "bar", "CONDITIONAL", 0, 0, 0, 0),
        FeedbackScene(160, "generatedImage", "鱼鉴与生成", "bar", "CONDITIONAL", R.string.rf_160_head, 0, R.string.rf_160_yes, 0),
        FeedbackScene(161, "longWait", "鱼鉴与生成", "hint", "CONDITIONAL", 0, 0, 0, 0),
        FeedbackScene(162, "readyRealm", "鱼鉴与生成", "ok", "CONDITIONAL", 0, 0, 0, 0),
    )
    operator fun get(number: Int) = all[number - 1].also { require(it.number == number && it.available) }
    fun inline(number: Int) = get(number).also { require(!it.pageOnly && it.priority < 3) }
}

enum class Risk(val number: Int) {
    FailedDraft(1), Draft(3), Retake(4), Edit(40), Photo(48), Video(49), Preview(65), Profile(91), Logout(105)
}

class DispatchOnce {
    private var consumed = false
    fun take(): Boolean {
        if (consumed) return false
        consumed = true
        return true
    }
}

class Decision {
    private val gate = DispatchOnce()
    fun resolve(destructive: Boolean, discard: () -> Unit, stay: () -> Unit) {
        if (gate.take()) { if (destructive) discard() else stay() }
    }
}

data class PickClock(val fromSheet: Boolean, val replace: Boolean, val elapsed: Int) {
    val intro get() = if (fromSheet) 158 else 0
    val nameStart get() = intro + if (replace) 0 else 172
    val unlock get() = nameStart + if (replace) 414 else 558
    val showSheet get() = elapsed < intro
    val showPending get() = !replace && elapsed < nameStart
    val locked get() = elapsed < unlock
    fun progress(start: Int, duration: Int) = ((elapsed - start).toFloat() / duration).coerceIn(0f, 1f)
    fun row(index: Int) = if (replace) 1f else progress(nameStart + 45 + 32 * index, 308)
}

fun <T> validChoices(items: List<T>, id: (T) -> String) =
    items.filter { id(it).isNotBlank() }.distinctBy(id).take(3)

class AttemptGate(private val identity: Any?) {
    private var open = true
    private var busy = false
    fun begin(current: Any?): Boolean {
        if (!open || busy || current != identity) return false
        busy = true
        return true
    }
    fun release() { busy = false }
    fun close() { open = false }
}

enum class Issue(val scene: Int) {
    Missing(19), Unreadable(20), Technical(24), NoFish(25), Blurred(26);
    companion object {
        fun resolve(valid: Boolean, gallery: Boolean, technical: Boolean, noFish: Boolean, quality: Boolean) = when {
            !valid -> if (gallery) Unreadable else Missing
            technical -> Technical
            noFish -> NoFish
            quality -> Blurred
            else -> Technical
        }
    }
}

object FeedbackPolicy {
    fun save(login: Boolean, unknown: Boolean, failed: Boolean) = when {
        login -> 7
        unknown -> 5
        failed -> 2
        else -> null
    }
    fun importIssue(total: Int, added: Int): Int? = when {
        total <= added -> null
        added == 0 -> 54
        else -> 53
    }
    fun canShow(current: Int?, next: Int) =
        current == null || FeedbackScenes.inline(next).priority >= FeedbackScenes.inline(current).priority

    fun saveRisk(retake: Boolean, failed: Boolean) = when {
        retake -> Risk.Retake
        failed -> Risk.FailedDraft
        else -> Risk.Draft
    }
    fun mediaRisk(preview: Boolean, video: Boolean) = when {
        preview -> Risk.Preview
        video -> Risk.Video
        else -> Risk.Photo
    }
    fun canConfirm(key: String, currentPhoto: Boolean, busy: Boolean) = key.isNotBlank() && currentPhoto && !busy
}
