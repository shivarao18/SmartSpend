export type Transaction = {
  id: string;
  postedAt: string;
  merchant: string;
  category: string;
  amount: number;
  description: string;
  accountName: string;
  accountLast4: string | null;
};

export type CategoryTotal = {
  category: string;
  spend: number;
  income: number;
  count: number;
};

export type MonthTotal = {
  month: string;
  spend: number;
  income: number;
};

export type MerchantTotal = {
  merchant: string;
  category: string;
  spend: number;
  count: number;
};

export type Summary = {
  from: string;
  to: string;
  spend: number;
  income: number;
  net: number;
  transactionCount: number;
  byCategory: CategoryTotal[];
  byMonth: MonthTotal[];
  topMerchants: MerchantTotal[];
  largestExpenses: Transaction[];
};

export type Overview = {
  summary: Summary | null;
  cacheStatus: string;
  recent: Transaction[];
  transactionCount: number;
  chunkCount: number;
  aiMode: string;
};

export type Figures = {
  kind: string;
  labelA: string | null;
  labelB: string | null;
  amountA: number | null;
  amountB: number | null;
  delta: number | null;
  category: string | null;
  merchant: string | null;
  total: number | null;
  transactionCount: number | null;
};

export type AgentReply = {
  answer: string;
  citations: Transaction[];
  toolsUsed: string[];
  figures: Figures | null;
  redactions: number;
};

export type ChatResponse = {
  conversationId: string;
  reply: AgentReply;
};

export type ImportReport = {
  transactionsImported: number;
  chunksCreated: number;
  redactions: number;
  batchId: string;
};

export type TransactionPage = {
  items: Transaction[];
  total: number;
  page: number;
  size: number;
};

export type ChatMessage = {
  role: "user" | "assistant";
  content: string;
  reply?: AgentReply;
};
