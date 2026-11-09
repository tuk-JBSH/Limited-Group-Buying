package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingCreateRequest;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingDetailResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingResponse;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.product.ProductSellerRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GroupBuyingServiceTest {

    private static final Long UID = 1L;
    private static final Long SID = 5L;
    private static final Long PID = 10L;

    @Mock
    private SellerRepository sellerRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductSellerRepository productSellerRepository;
    @Mock
    private GroupBuyingRepository groupBuyingRepository;
    @InjectMocks
    private GroupBuyingService groupBuyingService;

    private Seller seller() {
        Seller seller = Seller.builder().businessNum("123-45-67890").storeName("테크스토어").build();
        ReflectionTestUtils.setField(seller, "sid", SID);
        return seller;
    }

    private Product product(int basePrice) {
        Product product = Product.builder().name("아티스트 한정판 LP 앨범").category(ProductCategory.ALBUM)
                .basePrice(basePrice).description("설명").build();
        ReflectionTestUtils.setField(product, "pid", PID);
        return product;
    }

    private GroupBuyingCreateRequest request(int priceGroupbuying, LocalDateTime startAt, LocalDateTime endAt) {
        return GroupBuyingCreateRequest.builder().pid(PID).round(1).qtyLimited(100)
                .priceGroupbuying(priceGroupbuying).startAt(startAt).endAt(endAt).build();
    }

    private GroupBuyingCreateRequest validRequest() {
        LocalDateTime now = LocalDateTime.now();
        return request(99000, now.plusDays(1), now.plusDays(2));
    }

    // 통과 경로(판매자·상품·취급 확인)까지 준비
    private void givenSellerAndProduct(int basePrice) {
        given(sellerRepository.findByUserUid(UID)).willReturn(Optional.of(seller()));
        given(productRepository.existsById(PID)).willReturn(true);
        given(productRepository.findById(PID)).willReturn(Optional.of(product(basePrice)));
        given(productSellerRepository.existsBySellerSidAndProductPid(SID, PID)).willReturn(true);
    }

    @Test
    @DisplayName("개설하면 qtySold 0, 서버가 계산한 할인율(34.0)로 저장하고, 응답에 sid·pid·상태가 담긴다")
    void create_success_savesWithComputedDiscountRate() {
        givenSellerAndProduct(150000);
        given(groupBuyingRepository.save(any(GroupBuying.class))).willAnswer(invocation -> {
            GroupBuying saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "gid", 1L);
            return saved;
        });
        GroupBuyingCreateRequest request = validRequest();

        GroupBuyingResponse response = groupBuyingService.createGroupBuying(UID, request);

        ArgumentCaptor<GroupBuying> captor = ArgumentCaptor.forClass(GroupBuying.class);
        verify(groupBuyingRepository).save(captor.capture());
        GroupBuying saved = captor.getValue();
        assertThat(saved.getQtySold()).isZero();
        assertThat(saved.getDiscountRate()).isEqualTo(34.0);
        assertThat(saved.getPriceGroupbuying()).isEqualTo(99000);
        assertThat(saved.getRound()).isEqualTo(1);
        assertThat(saved.getQtyLimited()).isEqualTo(100);
        assertThat(response.getGid()).isEqualTo(1L);
        assertThat(response.getSid()).isEqualTo(SID);
        assertThat(response.getPid()).isEqualTo(PID);
        assertThat(response.getQtySold()).isZero();
        assertThat(response.getDiscountRate()).isEqualTo(34.0);
        assertThat(response.getStatus()).isEqualTo(GroupBuyingStatus.UPCOMING);
    }

    @Test
    @DisplayName("할인율은 소수 첫째 자리까지 반올림한다 (150,000원 → 100,000원 = 33.3)")
    void create_discountRate_roundedToOneDecimal() {
        givenSellerAndProduct(150000);
        given(groupBuyingRepository.save(any(GroupBuying.class))).willAnswer(invocation -> invocation.getArgument(0));
        LocalDateTime now = LocalDateTime.now();

        GroupBuyingResponse response = groupBuyingService.createGroupBuying(UID, request(100000, now.plusDays(1), now.plusDays(2)));

        assertThat(response.getDiscountRate()).isEqualTo(33.3);
    }

    @Test
    @DisplayName("할인가가 기본가와 같으면 허용되고 할인율은 0.0")
    void create_priceEqualsBasePrice_allowed() {
        givenSellerAndProduct(150000);
        given(groupBuyingRepository.save(any(GroupBuying.class))).willAnswer(invocation -> invocation.getArgument(0));
        LocalDateTime now = LocalDateTime.now();

        GroupBuyingResponse response = groupBuyingService.createGroupBuying(UID, request(150000, now.plusDays(1), now.plusDays(2)));

        assertThat(response.getDiscountRate()).isEqualTo(0.0);
    }

    @Test
    @DisplayName("이미 오픈 시각이 지난 시작 일시로 개설하면 응답 상태는 ONGOING (저장 상태와 별개로 계산)")
    void create_startInPast_responseIsOngoing() {
        givenSellerAndProduct(150000);
        given(groupBuyingRepository.save(any(GroupBuying.class))).willAnswer(invocation -> invocation.getArgument(0));
        LocalDateTime now = LocalDateTime.now();

        GroupBuyingResponse response = groupBuyingService.createGroupBuying(UID, request(99000, now.minusHours(1), now.plusHours(1)));

        assertThat(response.getStatus()).isEqualTo(GroupBuyingStatus.ONGOING);
    }

    @Test
    @DisplayName("판매자 정보가 없으면 FORBIDDEN_ACCESS")
    void create_notSeller_throwsForbidden() {
        given(sellerRepository.findByUserUid(UID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> groupBuyingService.createGroupBuying(UID, validRequest()))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN_ACCESS);
        verify(groupBuyingRepository, never()).save(any());
    }

    @Test
    @DisplayName("존재하지 않는 상품이면 RESOURCE_NOT_FOUND")
    void create_unknownProduct_throwsNotFound() {
        given(sellerRepository.findByUserUid(UID)).willReturn(Optional.of(seller()));
        given(productRepository.existsById(PID)).willReturn(false);

        assertThatThrownBy(() -> groupBuyingService.createGroupBuying(UID, validRequest()))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);
        verify(groupBuyingRepository, never()).save(any());
    }

    @Test
    @DisplayName("판매자가 취급하지 않는 상품이면 FORBIDDEN_ACCESS")
    void create_productNotHandledBySeller_throwsForbidden() {
        given(sellerRepository.findByUserUid(UID)).willReturn(Optional.of(seller()));
        given(productRepository.existsById(PID)).willReturn(true);
        given(productRepository.findById(PID)).willReturn(Optional.of(product(150000)));
        given(productSellerRepository.existsBySellerSidAndProductPid(SID, PID)).willReturn(false);

        assertThatThrownBy(() -> groupBuyingService.createGroupBuying(UID, validRequest()))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN_ACCESS);
        verify(groupBuyingRepository, never()).save(any());
    }

    @Test
    @DisplayName("시작 일시가 종료 일시와 같거나 늦으면 INVALID_INPUT")
    void create_startNotBeforeEnd_throwsInvalidInput() {
        givenSellerAndProduct(150000);
        LocalDateTime base = LocalDateTime.now().plusDays(1);

        assertThatThrownBy(() -> groupBuyingService.createGroupBuying(UID, request(99000, base, base)))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> groupBuyingService.createGroupBuying(UID, request(99000, base.plusHours(1), base)))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        verify(groupBuyingRepository, never()).save(any());
    }

    @Test
    @DisplayName("할인가가 기본가보다 크면 INVALID_INPUT")
    void create_priceOverBasePrice_throwsInvalidInput() {
        givenSellerAndProduct(150000);
        LocalDateTime now = LocalDateTime.now();

        assertThatThrownBy(() -> groupBuyingService.createGroupBuying(UID, request(150001, now.plusDays(1), now.plusDays(2))))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        verify(groupBuyingRepository, never()).save(any());
    }

    @Test
    @DisplayName("같은 판매자·상품·회차가 이미 있으면 DUPLICATE_ROUND")
    void create_duplicateRound_throwsDuplicate() {
        givenSellerAndProduct(150000);
        given(groupBuyingRepository.existsBySellerSidAndProductPidAndRound(SID, PID, 1)).willReturn(true);

        assertThatThrownBy(() -> groupBuyingService.createGroupBuying(UID, validRequest()))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.DUPLICATE_ROUND);
        verify(groupBuyingRepository, never()).save(any());
    }

    @Test
    @DisplayName("상세 조회는 상품·판매자 요약, 잔여 수량, 유효 상태를 담아 반환한다")
    void getGroupBuying_returnsDetailWithSummaries() {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying groupBuying = GroupBuying.builder().seller(seller()).product(product(150000)).round(2)
                .qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(now.minusHours(1)).endAt(now.plusHours(1)).build();
        ReflectionTestUtils.setField(groupBuying, "gid", 7L);
        ReflectionTestUtils.setField(groupBuying, "qtySold", 45);
        given(groupBuyingRepository.findById(7L)).willReturn(Optional.of(groupBuying));

        GroupBuyingDetailResponse response = groupBuyingService.getGroupBuying(7L);

        assertThat(response.getGid()).isEqualTo(7L);
        assertThat(response.getRound()).isEqualTo(2);
        assertThat(response.getProduct().getPid()).isEqualTo(PID);
        assertThat(response.getProduct().getName()).isEqualTo("아티스트 한정판 LP 앨범");
        assertThat(response.getProduct().getBasePrice()).isEqualTo(150000);
        assertThat(response.getSeller().getSid()).isEqualTo(SID);
        assertThat(response.getSeller().getStoreName()).isEqualTo("테크스토어");
        assertThat(response.getQtySold()).isEqualTo(45);
        assertThat(response.getRemainingQty()).isEqualTo(55);
        assertThat(response.getDiscountRate()).isEqualTo(34.0);
        assertThat(response.getStatus()).isEqualTo(GroupBuyingStatus.ONGOING);
    }

    @Test
    @DisplayName("존재하지 않는 gid면 RESOURCE_NOT_FOUND")
    void getGroupBuying_unknownGid_throwsNotFound() {
        given(groupBuyingRepository.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> groupBuyingService.getGroupBuying(99L))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);
    }
}
