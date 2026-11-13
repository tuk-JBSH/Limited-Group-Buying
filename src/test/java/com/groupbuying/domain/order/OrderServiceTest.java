package com.groupbuying.domain.order;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.payment.PaymentRepository;
import com.groupbuying.domain.payment.PaymentStatus;
import com.groupbuying.common.response.PageResponse;
import com.groupbuying.domain.order.dto.OrderCreateRequest;
import com.groupbuying.domain.order.dto.OrderCancelResponse;
import com.groupbuying.domain.order.dto.OrderDetailResponse;
import com.groupbuying.domain.order.dto.OrderListItemResponse;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// 서비스는 LocalDateTime.now()를 직접 쓰므로, 공동구매의 기간을 "지금" 기준 상대 시각으로 만든다.
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final Long UID = 1L;
    private static final Long GID = 3L;
    private static final List<OrderStatus> ACTIVE =
            List.of(OrderStatus.ORDER_CREATED, OrderStatus.PAYMENT_COMPLETED);

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private GroupBuyingRepository groupBuyingRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ExpiredOrderCanceller expiredOrderCanceller;
    @Mock
    private PaymentRepository paymentRepository;
    @InjectMocks
    private OrderService orderService;

    private User user;

    @BeforeEach
    void setUp() {
        user = User.builder().email("a@abc.com").password("hashed").name("테스트").build();
    }

    private GroupBuying groupBuying(int qtyLimited, int qtySold, LocalDateTime startAt, LocalDateTime endAt) {
        GroupBuying groupBuying = GroupBuying.builder().round(1).qtyLimited(qtyLimited)
                .priceGroupbuying(99000).discountRate(34.0).startAt(startAt).endAt(endAt).build();
        ReflectionTestUtils.setField(groupBuying, "gid", GID);
        ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        return groupBuying;
    }

    private GroupBuying ongoing(int qtyLimited, int qtySold) {
        LocalDateTime now = LocalDateTime.now();
        return groupBuying(qtyLimited, qtySold, now.minusHours(1), now.plusHours(1));
    }

    private OrderCreateRequest request(int qty) {
        return OrderCreateRequest.builder().gid(GID).qty(qty).deliveryAddress("서울특별시 강남구 테헤란로 123").build();
    }

    private void givenUserAndGroupBuying(GroupBuying groupBuying) {
        given(userRepository.findByUidOnPessimisticLock(UID)).willReturn(Optional.of(user));
        given(groupBuyingRepository.findById(GID)).willReturn(Optional.of(groupBuying));
    }

    @Test
    @DisplayName("성공: 재고 차감 쿼리가 성공하고 ORDER_CREATED 주문이 저장되며 created=true로 반환된다")
    void createOrder_success() {
        GroupBuying groupBuying = ongoing(100, 10);
        givenUserAndGroupBuying(groupBuying);
        given(groupBuyingRepository.reserveStockIfAvailable(GID, 1)).willReturn(1);
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.empty());
        given(orderRepository.save(any(Order.class))).willAnswer(inv -> {
            Order order = inv.getArgument(0);
            ReflectionTestUtils.setField(order, "oid", 10001L);
            return order;
        });

        LocalDateTime before = LocalDateTime.now();
        OrderResult result = orderService.createOrder(UID, request(1));
        LocalDateTime after = LocalDateTime.now();

        assertThat(result.isCreated()).isTrue();
        assertThat(result.getOrderResponse().getOid()).isEqualTo(10001L);
        assertThat(result.getOrderResponse().getGid()).isEqualTo(GID);
        verify(groupBuyingRepository).reserveStockIfAvailable(GID, 1);

        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(captor.capture());
        Order saved = captor.getValue();
        assertThat(saved.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(saved.getQty()).isEqualTo(1);
        assertThat(saved.getUnitPrice()).isEqualTo(99000);
        assertThat(saved.getTotalAmount()).isEqualTo(99000);
        assertThat(saved.getDeliveryAddress()).isEqualTo("서울특별시 강남구 테헤란로 123");
        assertThat(saved.getExpiresAt()).isEqualTo(saved.getCreatedAt().plusMinutes(5));
        assertThat(saved.getCreatedAt()).isBetween(before, after);   // 서비스가 정한 now가 그대로 생성 시각이 된다
        assertThat(saved.getGroupBuying()).isSameAs(groupBuying);
    }

    @Test
    @DisplayName("재고 차감 쿼리가 1행을 갱신하면 성공한다 (재고 경계 판정은 SQL 조건이 하고, 경계값은 저장소 테스트가 검증한다)")
    void createOrder_lastOne_succeeds() {
        GroupBuying groupBuying = ongoing(100, 99);
        givenUserAndGroupBuying(groupBuying);
        given(groupBuyingRepository.reserveStockIfAvailable(GID, 1)).willReturn(1);
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.empty());
        given(orderRepository.save(any(Order.class))).willAnswer(inv -> inv.getArgument(0));

        OrderResult result = orderService.createOrder(UID, request(1));

        assertThat(result.isCreated()).isTrue();
        verify(groupBuyingRepository).reserveStockIfAvailable(GID, 1);
    }

    @Test
    @DisplayName("진행 중 주문이 있으면 새로 만들지 않고 기존 주문을 created=false로 반환한다 (재고·저장 변화 없음)")
    void createOrder_existingActive_returnsExisting() {
        GroupBuying groupBuying = ongoing(100, 10);
        givenUserAndGroupBuying(groupBuying);
        Order existing = Order.builder().groupBuying(groupBuying).user(user).deliveryAddress("기존 주소")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now().minusMinutes(1)).build();
        ReflectionTestUtils.setField(existing, "oid", 777L);
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.of(existing));

        OrderResult result = orderService.createOrder(UID, request(1));

        assertThat(result.isCreated()).isFalse();
        assertThat(result.getOrderResponse().getOid()).isEqualTo(777L);
        assertThat(result.getOrderResponse().getDeliveryAddress()).isEqualTo("기존 주소");
        assertThat(groupBuying.getQtySold()).isEqualTo(10);
        verify(orderRepository, never()).save(any());
        verify(groupBuyingRepository, never()).reserveStockIfAvailable(anyLong(), anyInt());
    }

    @Test
    @DisplayName("기존 주문 반환은 판매 기간·품절 검사보다 먼저다 (마감 후에도 내 주문 응답은 동일)")
    void createOrder_existingActive_beforePeriodAndStockChecks() {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying ended = groupBuying(100, 100, now.minusHours(3), now.minusHours(1));
        givenUserAndGroupBuying(ended);
        Order existing = Order.builder().groupBuying(ended).user(user).deliveryAddress("주소")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(now.minusHours(2)).build();
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.of(existing));

        OrderResult result = orderService.createOrder(UID, request(5));

        assertThat(result.isCreated()).isFalse();
    }

    @Test
    @DisplayName("순서: 사용자 행을 가장 먼저 잠그고, 공동구매는 잠금 없이 읽고, 재고 차감은 진행 중 주문 확인 뒤 맨 마지막에 한다")
    void createOrder_locksUserFirst_reservesStockLast() {
        GroupBuying groupBuying = ongoing(100, 10);
        givenUserAndGroupBuying(groupBuying);
        given(orderRepository.findActiveOrder(any(), any(), any())).willReturn(Optional.empty());
        given(groupBuyingRepository.reserveStockIfAvailable(GID, 1)).willReturn(1);
        given(orderRepository.save(any(Order.class))).willAnswer(inv -> inv.getArgument(0));

        orderService.createOrder(UID, request(1));

        InOrder inOrder = inOrder(userRepository, groupBuyingRepository, orderRepository);
        inOrder.verify(userRepository).findByUidOnPessimisticLock(UID);
        inOrder.verify(groupBuyingRepository).findById(GID);
        inOrder.verify(orderRepository).findActiveOrder(eq(UID), eq(GID), any());
        inOrder.verify(groupBuyingRepository).reserveStockIfAvailable(GID, 1);
        inOrder.verify(orderRepository).save(any(Order.class));
        verify(userRepository, never()).findById(any());
    }

    @Test
    @DisplayName("사용자가 없으면 UNAUTHORIZED")
    void createOrder_userNotFound() {
        given(userRepository.findByUidOnPessimisticLock(UID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrder(UID, request(1))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.UNAUTHORIZED);
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("공동구매가 없으면 RESOURCE_NOT_FOUND")
    void createOrder_groupBuyingNotFound() {
        given(userRepository.findByUidOnPessimisticLock(UID)).willReturn(Optional.of(user));
        given(groupBuyingRepository.findById(GID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrder(UID, request(1))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("오픈 전(UPCOMING)이면 INVALID_PERIOD, 재고·저장 변화 없음")
    void createOrder_upcoming_throwsInvalidPeriod() {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying upcoming = groupBuying(100, 0, now.plusHours(1), now.plusHours(2));
        givenUserAndGroupBuying(upcoming);
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrder(UID, request(1))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_PERIOD);
        assertThat(upcoming.getQtySold()).isZero();
        verify(orderRepository, never()).save(any());
        verify(groupBuyingRepository, never()).reserveStockIfAvailable(anyLong(), anyInt());
    }

    @Test
    @DisplayName("마감 후(ENDED)이면 INVALID_PERIOD (재고가 남아 있어도)")
    void createOrder_ended_throwsInvalidPeriod() {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying ended = groupBuying(100, 0, now.minusHours(2), now.minusSeconds(1));
        givenUserAndGroupBuying(ended);
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrder(UID, request(1))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_PERIOD);
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("기간 안에서 재고 차감 쿼리가 0행이면(품절) INVALID_PERIOD가 아니라 OUT_OF_STOCK이고 주문을 저장하지 않는다")
    void createOrder_soldOutWithinPeriod_throwsOutOfStock() {
        GroupBuying soldOut = ongoing(100, 100);
        givenUserAndGroupBuying(soldOut);
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.empty());
        given(groupBuyingRepository.reserveStockIfAvailable(GID, 1)).willReturn(0);

        assertThatThrownBy(() -> orderService.createOrder(UID, request(1))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.OUT_OF_STOCK);
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("최대 수량(1)을 넘으면 EXCEEDED_MAX_QUANTITY, 재고·저장 변화 없음")
    void createOrder_overMaxQuantity_throws() {
        GroupBuying groupBuying = ongoing(100, 10);
        givenUserAndGroupBuying(groupBuying);
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrder(UID, request(2))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.EXCEEDED_MAX_QUANTITY);
        assertThat(groupBuying.getQtySold()).isEqualTo(10);
        verify(orderRepository, never()).save(any());
        verify(groupBuyingRepository, never()).reserveStockIfAvailable(anyLong(), anyInt());
    }

    @Test
    @DisplayName("검사 순서: 수량 초과가 재고 부족보다 먼저 판정된다")
    void createOrder_overMaxQuantity_beforeOutOfStock() {
        givenUserAndGroupBuying(ongoing(100, 100));
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrder(UID, request(2))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.EXCEEDED_MAX_QUANTITY);
    }

    @Test
    @DisplayName("검사 순서: 판매 기간이 수량 초과보다 먼저 판정된다")
    void createOrder_period_beforeMaxQuantity() {
        LocalDateTime now = LocalDateTime.now();
        givenUserAndGroupBuying(groupBuying(100, 0, now.plusHours(1), now.plusHours(2)));
        given(orderRepository.findActiveOrder(UID, GID, ACTIVE)).willReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrder(UID, request(2))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_PERIOD);
    }

    @Test
    @DisplayName("진행 중 주문 조회에는 ORDER_CREATED, PAYMENT_COMPLETED 두 상태만 넘긴다 (CANCELLED 제외)")
    void createOrder_queriesOnlyActiveStatuses() {
        givenUserAndGroupBuying(ongoing(100, 0));
        given(orderRepository.findActiveOrder(eq(UID), eq(GID), any())).willReturn(Optional.empty());
        given(groupBuyingRepository.reserveStockIfAvailable(GID, 1)).willReturn(1);
        given(orderRepository.save(any(Order.class))).willAnswer(inv -> inv.getArgument(0));

        orderService.createOrder(UID, request(1));

        ArgumentCaptor<List<OrderStatus>> captor = ArgumentCaptor.forClass(List.class);
        verify(orderRepository).findActiveOrder(eq(UID), eq(GID), captor.capture());
        assertThat(captor.getValue()).containsExactlyInAnyOrder(OrderStatus.ORDER_CREATED, OrderStatus.PAYMENT_COMPLETED);
    }

    // ---- getMyOrders ----

    private Order orderWithProduct(String productName, long oid) {
        Product product = Product.builder().name(productName).category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build();
        GroupBuying groupBuying = ongoing(100, 0);
        ReflectionTestUtils.setField(groupBuying, "product", product);
        Order order = Order.builder().groupBuying(groupBuying).user(user).deliveryAddress("주소")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now()).build();
        ReflectionTestUtils.setField(order, "oid", oid);
        return order;
    }

    @Test
    @DisplayName("getMyOrders: 허용 범위를 벗어난 page·size는 INVALID_INPUT이고 조회하지 않는다")
    void getMyOrders_outOfRange_throws() {
        assertThatThrownBy(() -> orderService.getMyOrders(UID, -1, 20)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> orderService.getMyOrders(UID, 0, 0)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> orderService.getMyOrders(UID, 0, 101)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        verify(orderRepository, never()).findMyOrders(any(), any());
    }

    @Test
    @DisplayName("getMyOrders: 경계값(page 0, size 1·100)은 허용되고 createdAt 내림차순 Pageable로 조회한다")
    void getMyOrders_boundaries_queryWithDescendingCreatedAt() {
        given(orderRepository.findMyOrders(eq(UID), any(Pageable.class))).willReturn(Page.empty());

        orderService.getMyOrders(UID, 0, 1);
        orderService.getMyOrders(UID, 3, 100);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(orderRepository, org.mockito.Mockito.times(2)).findMyOrders(eq(UID), captor.capture());
        Pageable first = captor.getAllValues().get(0);
        Pageable second = captor.getAllValues().get(1);
        assertThat(first.getPageNumber()).isZero();
        assertThat(first.getPageSize()).isEqualTo(1);
        assertThat(second.getPageNumber()).isEqualTo(3);
        assertThat(second.getPageSize()).isEqualTo(100);
        assertThat(second.getSort().getOrderFor("createdAt")).isNotNull();
        assertThat(second.getSort().getOrderFor("createdAt").getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    @DisplayName("getMyOrders: 주문을 응답 DTO로 바꾸고 페이지 정보를 그대로 전달한다")
    void getMyOrders_mapsContentAndPageInfo() {
        Order a = orderWithProduct("상품A", 1L);
        Order b = orderWithProduct("상품B", 2L);
        Page<Order> page = new PageImpl<>(List.of(a, b), PageRequest.of(1, 2), 5);
        given(orderRepository.findMyOrders(eq(UID), any(Pageable.class))).willReturn(page);

        PageResponse<OrderListItemResponse> result = orderService.getMyOrders(UID, 1, 2);

        assertThat(result.getContent()).extracting(OrderListItemResponse::getProductName).containsExactly("상품A", "상품B");
        assertThat(result.getContent()).extracting(OrderListItemResponse::getOid).containsExactly(1L, 2L);
        assertThat(result.getPageNumber()).isEqualTo(1);
        assertThat(result.getPageSize()).isEqualTo(2);
        assertThat(result.getTotalElements()).isEqualTo(5);
        assertThat(result.getTotalPages()).isEqualTo(3);
        assertThat(result.isLast()).isFalse();
    }

    // ---- getOrder ----

    @Test
    @DisplayName("getOrder: 본인 주문이면 상세 응답을 반환한다")
    void getOrder_owner_returnsDetail() {
        ReflectionTestUtils.setField(user, "uid", UID);
        Order order = orderWithProduct("상품A", 10L);
        ReflectionTestUtils.setField(order, "user", user);
        given(orderRepository.findDetailById(10L)).willReturn(Optional.of(order));

        OrderDetailResponse result = orderService.getOrder(UID, 10L);

        assertThat(result.getOid()).isEqualTo(10L);
        assertThat(result.getProduct().getName()).isEqualTo("상품A");
    }

    @Test
    @DisplayName("getOrder: 다른 사용자의 주문이면 FORBIDDEN_ACCESS")
    void getOrder_otherUser_throwsForbidden() {
        ReflectionTestUtils.setField(user, "uid", 999L);
        Order order = orderWithProduct("상품A", 10L);
        ReflectionTestUtils.setField(order, "user", user);
        given(orderRepository.findDetailById(10L)).willReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.getOrder(UID, 10L)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN_ACCESS);
    }

    @Test
    @DisplayName("getOrder: 없는 주문이면 RESOURCE_NOT_FOUND")
    void getOrder_notFound_throws() {
        given(orderRepository.findDetailById(10L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrder(UID, 10L)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);
    }

    // ---- cancelOrder ----

    private Order orderOf(long ownerUid, int qtySold, OrderStatus status) {
        User owner = User.builder().email("o@abc.com").password("hashed").name("주문자").build();
        ReflectionTestUtils.setField(owner, "uid", ownerUid);
        GroupBuying groupBuying = ongoing(100, qtySold);
        Order order = Order.builder().groupBuying(groupBuying).user(owner).deliveryAddress("주소")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now()).build();
        ReflectionTestUtils.setField(order, "oid", 10L);
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    @Test
    @DisplayName("cancelOrder: 본인 주문이면 CANCELLED가 되고 재고 복구 쿼리를 주문 수량만큼 호출한다")
    void cancelOrder_owner_cancelsAndRestoresStock() {
        Order order = orderOf(UID, 10, OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(10L)).willReturn(Optional.of(order));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);

        OrderCancelResponse result = orderService.cancelOrder(UID, 10L);

        assertThat(result.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(result.getCancelledAt()).isNotNull();
        verify(groupBuyingRepository).releaseStockIfPossible(GID, 1);
    }

    @Test
    @DisplayName("cancelOrder: 주문 행을 먼저 잠그고 그 다음에 재고 복구 쿼리를 호출하며, 잠금 없는 findByOid와 공동구매 조회는 쓰지 않는다")
    void cancelOrder_locksOrderThenReleasesStock() {
        Order order = orderOf(UID, 10, OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(10L)).willReturn(Optional.of(order));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);

        orderService.cancelOrder(UID, 10L);

        InOrder inOrder = inOrder(orderRepository, groupBuyingRepository);
        inOrder.verify(orderRepository).findByOidOnPessimisticLock(10L);
        inOrder.verify(groupBuyingRepository).releaseStockIfPossible(GID, 1);
        verify(orderRepository, never()).findByOid(any());
        verify(groupBuyingRepository, never()).findById(any());
    }

    @Test
    @DisplayName("cancelOrder: 재고 복구 쿼리가 0행이면(판매 수량보다 많이 되돌리려는 정합성 위반) IllegalStateException")
    void cancelOrder_releaseAffectsNoRow_throwsIllegalState() {
        Order order = orderOf(UID, 10, OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(10L)).willReturn(Optional.of(order));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(0);

        assertThatThrownBy(() -> orderService.cancelOrder(UID, 10L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("cancelOrder: 이미 처리된 주문이면 ALREADY_PROCESSED_ORDER이고 재고 복구 쿼리를 호출하지 않는다")
    void cancelOrder_alreadyProcessed_throwsAndStockUntouched() {
        Order cancelled = orderOf(UID, 10, OrderStatus.CANCELLED);
        Order paid = orderOf(UID, 10, OrderStatus.PAYMENT_COMPLETED);
        given(orderRepository.findByOidOnPessimisticLock(10L)).willReturn(Optional.of(cancelled), Optional.of(paid));

        assertThatThrownBy(() -> orderService.cancelOrder(UID, 10L)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);
        assertThatThrownBy(() -> orderService.cancelOrder(UID, 10L)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);

        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }

    @Test
    @DisplayName("cancelOrder: 다른 사용자의 주문이면 FORBIDDEN_ACCESS이고 상태·재고는 그대로다")
    void cancelOrder_otherUser_throwsForbiddenAndUnchanged() {
        Order order = orderOf(999L, 10, OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(10L)).willReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(UID, 10L)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN_ACCESS);

        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }

    @Test
    @DisplayName("cancelOrder: 결제가 진행 중(PENDING 결제 있음)이면 PAYMENT_IN_PROGRESS이고 상태·재고는 그대로다")
    void cancelOrder_paymentInProgress_throws() {
        Order order = orderOf(UID, 10, OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(10L)).willReturn(Optional.of(order));
        given(paymentRepository.existsByOrderOidAndStatus(10L, PaymentStatus.PENDING)).willReturn(true);

        assertThatThrownBy(() -> orderService.cancelOrder(UID, 10L)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.PAYMENT_IN_PROGRESS);

        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }

    @Test
    @DisplayName("cancelOrder 검사 순서: 본인 확인(403)이 결제 진행 중 확인보다 먼저다 (타인의 결제 상태를 알려주지 않는다)")
    void cancelOrder_forbidden_beforePaymentInProgress() {
        Order order = orderOf(999L, 10, OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(10L)).willReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(UID, 10L)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN_ACCESS);
        verify(paymentRepository, never()).existsByOrderOidAndStatus(any(), any());
    }

    @Test
    @DisplayName("cancelOrder: 없는 주문이면 RESOURCE_NOT_FOUND")
    void cancelOrder_notFound_throws() {
        given(orderRepository.findByOidOnPessimisticLock(10L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.cancelOrder(UID, 10L)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);
        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }

    // ---- cancelExpiredOrders (id 목록 조회 + 100건 묶음 취소, 묶음 실패 시 그 묶음만 건별 재시도) ----

    private static List<Long> oids(long from, long to) {
        return LongStream.rangeClosed(from, to).boxed().toList();
    }

    @Test
    @DisplayName("cancelExpiredOrders: 묶음 호출이 반환한 취소 건수를 합산한다")
    void cancelExpiredOrders_sumsBatchResult() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0, 0);
        given(orderRepository.findOidInExpiredOrders(OrderStatus.ORDER_CREATED, now)).willReturn(List.of(1L, 2L, 3L));
        given(expiredOrderCanceller.cancelBatchIfExpired(List.of(1L, 2L, 3L), now)).willReturn(2);   // 한 건은 그 사이 다른 쪽이 처리함

        int count = orderService.cancelExpiredOrders(now);

        assertThat(count).isEqualTo(2);
        verify(expiredOrderCanceller, never()).cancelIfExpired(anyLong(), any());
    }

    @Test
    @DisplayName("cancelExpiredOrders: 250건은 100·100·50건 묶음 3번으로 나눠 호출하고, 같은 now를 넘긴다")
    void cancelExpiredOrders_splitsIntoBatches() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0, 0);
        given(orderRepository.findOidInExpiredOrders(OrderStatus.ORDER_CREATED, now)).willReturn(oids(1, 250));
        given(expiredOrderCanceller.cancelBatchIfExpired(any(), eq(now))).willReturn(100, 100, 50);

        int count = orderService.cancelExpiredOrders(now);

        assertThat(count).isEqualTo(250);
        verify(expiredOrderCanceller).cancelBatchIfExpired(oids(1, 100), now);
        verify(expiredOrderCanceller).cancelBatchIfExpired(oids(101, 200), now);
        verify(expiredOrderCanceller).cancelBatchIfExpired(oids(201, 250), now);
        verify(expiredOrderCanceller, times(3)).cancelBatchIfExpired(any(), any());
    }

    @Test
    @DisplayName("cancelExpiredOrders: 묶음 경계(99·100·101·200건)에서 묶음 수가 맞다")
    void cancelExpiredOrders_batchBoundaries() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0, 0);
        int[][] cases = {{99, 1}, {100, 1}, {101, 2}, {200, 2}};
        for (int[] c : cases) {
            org.mockito.Mockito.clearInvocations(expiredOrderCanceller);
            given(orderRepository.findOidInExpiredOrders(OrderStatus.ORDER_CREATED, now)).willReturn(oids(1, c[0]));

            orderService.cancelExpiredOrders(now);

            verify(expiredOrderCanceller, times(c[1])).cancelBatchIfExpired(any(), eq(now));
        }
    }

    @Test
    @DisplayName("cancelExpiredOrders: 묶음이 예외를 던지면 그 묶음의 모든 주문을 건별로 재시도하고, 다른 묶음은 건별로 가지 않는다")
    void cancelExpiredOrders_retriesOnlyFailedBatchOneByOne() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0, 0);
        given(orderRepository.findOidInExpiredOrders(OrderStatus.ORDER_CREATED, now)).willReturn(oids(1, 150));
        given(expiredOrderCanceller.cancelBatchIfExpired(oids(1, 100), now)).willThrow(new IllegalStateException("재고 복구 실패"));
        given(expiredOrderCanceller.cancelBatchIfExpired(oids(101, 150), now)).willReturn(50);
        given(expiredOrderCanceller.cancelIfExpired(anyLong(), eq(now))).willReturn(true);

        int count = orderService.cancelExpiredOrders(now);

        assertThat(count).isEqualTo(150);   // 재시도 100건 + 정상 묶음 50건
        for (long oid = 1; oid <= 100; oid++) {
            verify(expiredOrderCanceller).cancelIfExpired(oid, now);
        }
        verify(expiredOrderCanceller, never()).cancelIfExpired(eq(101L), any());
        verify(expiredOrderCanceller, times(100)).cancelIfExpired(anyLong(), any());
    }

    @Test
    @DisplayName("cancelExpiredOrders: 재시도 중 한 건이 또 실패해도 나머지는 계속 처리하고, 실패한 건은 건수에서 뺀다")
    void cancelExpiredOrders_continuesAfterFailure() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0, 0);
        given(orderRepository.findOidInExpiredOrders(OrderStatus.ORDER_CREATED, now)).willReturn(List.of(1L, 2L, 3L));
        given(expiredOrderCanceller.cancelBatchIfExpired(List.of(1L, 2L, 3L), now)).willThrow(new IllegalStateException("묶음 실패"));
        given(expiredOrderCanceller.cancelIfExpired(1L, now)).willReturn(true);
        given(expiredOrderCanceller.cancelIfExpired(2L, now)).willThrow(new IllegalStateException("재고 복구 실패"));
        given(expiredOrderCanceller.cancelIfExpired(3L, now)).willReturn(false);   // 그 사이 다른 쪽이 처리함

        int count = orderService.cancelExpiredOrders(now);

        assertThat(count).isEqualTo(1);
        verify(expiredOrderCanceller).cancelIfExpired(3L, now);   // 실패한 건 뒤의 주문도 처리됨
    }

    @Test
    @DisplayName("cancelExpiredOrders: 만료된 주문이 없으면 0이고 묶음·건별 취소를 호출하지 않는다")
    void cancelExpiredOrders_empty() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0, 0);
        given(orderRepository.findOidInExpiredOrders(OrderStatus.ORDER_CREATED, now)).willReturn(List.of());

        assertThat(orderService.cancelExpiredOrders(now)).isZero();
        verify(expiredOrderCanceller, never()).cancelBatchIfExpired(any(), any());
        verify(expiredOrderCanceller, never()).cancelIfExpired(anyLong(), any());
    }
}
