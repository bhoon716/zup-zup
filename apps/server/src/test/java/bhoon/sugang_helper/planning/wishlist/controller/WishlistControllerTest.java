package bhoon.sugang_helper.planning.wishlist.controller;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bhoon.sugang_helper.planning.wishlist.dto.response.WishlistResponse;
import bhoon.sugang_helper.planning.wishlist.dto.response.WishlistToggleResponse;
import bhoon.sugang_helper.planning.wishlist.service.WishlistService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class WishlistControllerTest {

    private static final String COURSE_KEY = "2026:2:ABC:01";
    private static final String PATH = "/api/v1/wishlist/{courseKey}";

    @Mock private WishlistService service;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new WishlistController(service)).build();
    }

    @Test
    void explicitWritesReturnSavedWishlistAndNoContentRespectively() throws Exception {
        WishlistResponse response = new WishlistResponse(7L, COURSE_KEY, "ABC", "01", "자료구조", null, "",
                "3", null, 10, 20, 10, LocalDateTime.of(2026, 12, 20, 0, 0));
        given(service.addWishlist(COURSE_KEY)).willReturn(response);

        mvc.perform(put(PATH, COURSE_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.courseKey").value(COURSE_KEY))
                .andExpect(jsonPath("$.courseName").value("자료구조"));
        mvc.perform(delete(PATH, COURSE_KEY))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(service).addWishlist(COURSE_KEY);
        verify(service).removeWishlist(COURSE_KEY);
    }

    @Test
    void legacyPostStillReturnsToggleResult() throws Exception {
        given(service.toggleWishlist(COURSE_KEY)).willReturn(WishlistToggleResponse.added());

        mvc.perform(post(PATH, COURSE_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wished").value(true));

        verify(service).toggleWishlist(COURSE_KEY);
    }
}
