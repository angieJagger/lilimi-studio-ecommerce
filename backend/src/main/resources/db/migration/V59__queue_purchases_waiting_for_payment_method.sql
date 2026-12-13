INSERT INTO purchase_documents (
    order_id,
    paid_at,
    sandbox
)
SELECT DISTINCT ON (payment.order_id)
    payment.order_id,
    payment.paid_at,
    NOT payment.livemode
FROM order_payment_attempts payment
JOIN orders customer_order
    ON customer_order.id = payment.order_id
WHERE payment.status = 'succeeded'
  AND payment.payment_method_type IS NULL
  AND payment.payment_method_lookup_attempts < 5
  AND customer_order.status <> 'cancelled'
  AND NOT EXISTS (
      SELECT 1
      FROM purchase_documents document
      WHERE document.order_id = payment.order_id
  )
ORDER BY
    payment.order_id,
    payment.paid_at,
    payment.id
ON CONFLICT (order_id) DO NOTHING;
