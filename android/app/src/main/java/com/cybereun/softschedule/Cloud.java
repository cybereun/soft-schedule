package com.cybereun.softschedule;

import android.app.PendingIntent;
import android.content.Context;
import com.google.android.gms.auth.api.identity.AuthorizationClient;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import java.util.Arrays;

/** 구글 로그인. 토큰은 구글 플레이 서비스가 맡아 두고, 화면에는 한 시간짜리만 넘긴다. */
final class Cloud {
    /** 드라이브 주소. 구글 등록 없이 만든 앱이면 비어 있고, 화면은 동기화 항목을 숨긴다. */
    static final String BASE = BuildConfig.CLOUD;
    private static final boolean FAKE = !BASE.isEmpty() && !BASE.equals("https://www.googleapis.com");
    private static volatile String last = "";

    interface Answer { void of(String token, String error); }

    private Cloud() { }

    static AuthorizationRequest request() {
        return AuthorizationRequest.builder().setRequestedScopes(Arrays.asList(
                new Scope("https://www.googleapis.com/auth/drive.appdata"), new Scope("https://www.googleapis.com/auth/calendar.events.owned"))).build();
    }

    /** 이미 허락했으면 토큰을, 아니면 "login"을 돌려준다. */
    static void ask(Context app, String what, boolean fresh, Answer answer) {
        ask(app, what, fresh, answer, i -> answer.of(null, "login"));
    }

    interface Consent { void show(PendingIntent i); }

    static void ask(Context app, String what, boolean fresh, Answer answer, Consent consent) {
        // 구글에 취소를 알리면 PC의 연결까지 끊기므로 이 휴대폰에서만 잊는다.
        if ("logout".equals(what)) { last = ""; answer.of("", null); return; }
        if (FAKE) { answer.of("fake-phone", null); return; }
        AuthorizationClient google = Identity.getAuthorizationClient(app);
        Runnable go = () -> google.authorize(request())
                .addOnSuccessListener(r -> {
                    if (r.hasResolution()) consent.show(r.getPendingIntent());
                    else token(r.getAccessToken(), answer);
                })
                .addOnFailureListener(e -> answer.of(null, "failed"));
        if (fresh && !last.isEmpty()) google.clearToken(ClearTokenRequest.builder().setToken(last).build()).addOnCompleteListener(t -> go.run());
        else go.run();
    }

    static void token(String token, Answer answer) {
        if (token == null) { answer.of(null, "failed"); return; }
        last = token;
        answer.of(token, null);
    }
}
