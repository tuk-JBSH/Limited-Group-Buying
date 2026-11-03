-- Column 추가: cancelled_at: 주문 취소(OrderStatus.ORDER_CREATED인 경우에 한해)
ALTER TABLE orders ADD COLUMN cancelled_at DATETIME(6);
