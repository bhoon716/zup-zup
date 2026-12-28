package bhoon.sugang_helper.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import bhoon.sugang_helper.common.api.web.ClientIp;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpTest {

    @ParameterizedTest
    @CsvSource({
            "' 192.0.2.1 , 192.0.2.2', 192.0.2.1",
            "' , 192.0.2.2', 127.0.0.1",
            ", 127.0.0.1"
    })
    @DisplayName("첫 전달 주소가 비어 있거나 헤더가 없으면 직접 연결 주소를 사용한다")
    void resolvesFirstAddressOrRemoteAddress(String forwardedFor, String expected) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }

        String address = ClientIp.resolve(request);

        assertThat(address).isEqualTo(expected);
    }
}
