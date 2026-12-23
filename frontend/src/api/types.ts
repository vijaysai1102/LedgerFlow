/** Money is a decimal string, exactly as the API sends it. Never convert it to a number for arithmetic. */
export type Money = string;
export type Role = 'CUSTOMER' | 'ADMIN' | 'AUDITOR';
export type AccountStatus = 'ACTIVE' | 'FROZEN' | 'CLOSED';
export type TransactionType = 'TRANSFER' | 'DEPOSIT' | 'WITHDRAWAL' | 'REVERSAL';
export type TransactionStatus = 'COMPLETED' | 'REJECTED' | 'REVERSED';
export type FlagStatus = 'OPEN' | 'UNDER_REVIEW' | 'RESOLVED' | 'DISMISSED';

export const TRANSFER_CATEGORIES = [
  'OTHER', 'RENT', 'GROCERIES', 'UTILITIES', 'DINING', 'TRANSPORT', 'ENTERTAINMENT', 'HEALTH', 'SAVINGS',
] as const;
export type Category = (typeof TRANSFER_CATEGORIES)[number] | 'INCOME' | 'CASH';

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export interface UserProfile {
  id: string;
  email: string;
  fullName: string;
  phone: string | null;
  roles: Role[];
  enabled: boolean;
  createdAt: string;
}

export interface Session {
  accessToken: string;
  expiresAt: string;
  user: UserProfile;
}

export interface Account {
  id: string;
  accountNumber: string;
  type: 'CHECKING' | 'SAVINGS';
  nickname: string;
  currency: string;
  status: AccountStatus;
  currentBalance: Money;
  availableBalance: Money;
  createdAt: string;
}

export interface ActivityEntry {
  entryId: number;
  transactionId: string;
  reference: string;
  transactionType: TransactionType;
  description: string | null;
  direction: 'DEBIT' | 'CREDIT';
  amount: Money;
  balanceAfter: Money;
  createdAt: string;
}

export interface Party {
  accountId: string | null;
  accountNumber: string;
  name: string;
}

export interface Transaction {
  id: string;
  reference: string;
  type: TransactionType;
  status: TransactionStatus;
  amount: Money;
  currency: string;
  source: Party;
  destination: Party;
  category: Category;
  description: string | null;
  rejectionCode: string | null;
  rejectionReason: string | null;
  reversalOf: string | null;
  correlationId: string;
  createdAt: string;
  direction: 'INCOMING' | 'OUTGOING' | 'INTERNAL' | null;
}

export interface SpendingReport {
  monthlyFlows: { month: string; incoming: Money; outgoing: Money }[];
  categories: { category: Category; amount: Money; transactions: number }[];
}

export interface Notification {
  id: string;
  eventType: string;
  title: string;
  body: string;
  createdAt: string;
  readAt: string | null;
}

export interface NotificationPage extends Page<Notification> {
  unreadCount: number;
}

export interface AdminAccount {
  id: string;
  accountNumber: string;
  type: string;
  status: AccountStatus;
  balance: Money;
  ownerName: string;
  ownerEmail: string;
  createdAt: string;
}

export interface Flag {
  id: string;
  transactionId: string;
  transactionReference: string;
  transactionType: TransactionType;
  transactionStatus: TransactionStatus;
  amount: Money;
  customerName: string;
  ruleCode: string;
  severity: 'LOW' | 'MEDIUM' | 'HIGH';
  reason: string;
  status: FlagStatus;
  reviewedBy: string | null;
  reviewNote: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface SystemStatistics {
  users: number;
  activeAccounts: number;
  frozenAccounts: number;
  customerFunds: Money;
  openFlags: number;
  pendingEvents: number;
  dailyVolumes: { date: string; completed: number; rejected: number; completedAmount: Money }[];
}

export interface AuditLog {
  id: number;
  occurredAt: string;
  actorId: string | null;
  actorEmail: string | null;
  action: string;
  entityType: string;
  entityId: string;
  detail: string | null;
  correlationId: string;
}

export interface Reconciliation {
  checkedAt: string;
  balanced: boolean;
  transactionCount: number;
  entryCount: number;
  totalDebits: Money;
  totalCredits: Money;
  sumOfAllBalances: Money;
  accountMismatches: { accountId: string; accountNumber: string; storedBalance: Money; ledgerBalance: Money }[];
  unbalancedTransactions: string[];
  overdrawnCustomerAccounts: string[];
}
