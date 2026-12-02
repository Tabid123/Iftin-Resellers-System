import { createFileRoute } from "@tanstack/react-router";
import { PageSuspense, lazyPage } from "@/lib/lazyPages";
const Page = lazyPage("BankGatewayPage");
export const Route = createFileRoute("/admin/bank-gateway")({
  codeSplitGroupings: [],
  head: () => ({meta:[{title:"Bank Gateway — Iftin Resellers"},{name:"robots",content:"noindex,nofollow"}]}),
  component: () => <PageSuspense><Page /></PageSuspense>,
});
