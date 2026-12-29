# Shop demo notice

The backend setting `lilimi.shop.demo` uses `LILIMI_SHOP_DEMO` and defaults to `true`.
It controls one PL/EN banner in the public shop layout. The frontend reads only
the public boolean from `GET /api/shop/configuration` once per application
instance. It keeps the notice visible while loading or if configuration fails;
there is no polling or background retry. The response is marked `no-store`.

Order and payment buttons use ordinary labels rather than repeating demo notices.
The initial order-received email does not repeat the demo announcement. Paid
purchase emails and PDFs retain their test marker based on the saved transaction's
`sandbox` flag, independently of the current banner setting. Existing saved email
and PDF snapshots are not rewritten.

This setting controls presentation only. Setting it to `false` does not enable
Stripe live payments or make the shop ready for real sales. The existing Stripe
integration still requires test keys and rejects live events. Before real sales,
complete live-payment support, legal documents and checkout declarations, seller
and tax configuration, fulfilment and production verification. Configure the
environment on the server, recreate the backend and reload the page to apply a
banner change. No frontend rebuild is required.
