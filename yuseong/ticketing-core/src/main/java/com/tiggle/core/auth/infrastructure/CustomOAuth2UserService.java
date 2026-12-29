package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.application.MemberInfo;
import com.tiggle.core.auth.application.MemberService;
import com.tiggle.core.auth.application.SocialMemberProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

/** 소셜 제공자 사용자 정보를 파싱하고 내부 회원 조회 또는 자동 가입을 수행하는 OAuth2 사용자 서비스입니다. */
@Service
@RequiredArgsConstructor
public class CustomOAuth2UserService extends DefaultOAuth2UserService {

    private final MemberService memberService;

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        OAuth2User oAuth2User = loadDefaultUser(userRequest);
        String registrationId = userRequest.getClientRegistration().getRegistrationId();
        OAuth2UserInfo userInfo = OAuth2UserInfoFactory.of(registrationId, oAuth2User.getAttributes());

        SocialMemberProfile profile = SocialMemberProfile.builder()
                .provider(userInfo.getProvider())
                .providerId(userInfo.getProviderId())
                .email(userInfo.getEmail())
                .name(userInfo.getName())
                .build();
        MemberInfo member = memberService.findOrRegisterSocialMember(profile);
        return new CustomOAuth2User(member.id(), member.role(), oAuth2User.getAttributes());
    }

    protected OAuth2User loadDefaultUser(OAuth2UserRequest userRequest) {
        return super.loadUser(userRequest);
    }
}
