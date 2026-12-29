package com.tiggle.core.support;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 주최자 전용 API는 M1-2에서 생기므로, 경로 권한을 확인하려고 테스트에만 둔 주최자 경로 */
@RestController
public class TestOrganizerController {

    public static final String PATH = "/api/v1/organizer/test-ping";

    @GetMapping(PATH)
    public String ping() {
        return "pong";
    }
}
