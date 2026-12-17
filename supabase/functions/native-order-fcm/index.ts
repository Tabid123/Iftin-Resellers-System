// Purchase-success notifications intentionally disabled. Public admin announcements remain enabled.
Deno.serve(() => Response.json({accepted:false,reason:"order_push_disabled"},{headers:{"Cache-Control":"no-store"}}));
