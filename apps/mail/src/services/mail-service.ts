/**
 * Application service, the composition root the UI talks to.
 *
 * It owns no state beyond its injected collaborators: it sequences the
 * repositories, the provider registry, the sync engine and the notifier so a
 * screen never has to know how a conversation is fetched or how a send is
 * persisted. Keeping this layer free of React makes it directly unit-testable
 * against `createMigratedDatabase()` + `MockMailProvider`.
 */

import type { Database } from '@/data/db/database';
import {
  deleteAccount,
  getAccount,
  insertAccount,
  listAccounts,
} from '@/data/repositories/accounts';
import {
  clearDownloadedAttachmentPaths,
  getAttachment,
  listAttachmentsByMessage,
  listAttachmentsByThread,
  listStarredRemoteAttachments,
  searchAttachmentsByName,
  type FileSearchHit,
  replaceMessageAttachments,
  setAttachmentDownloaded,
  setAttachmentState,
} from '@/data/repositories/attachments';
import {
  deleteDraft as deleteDraftRow,
  getDraft,
  listDrafts as listDraftsRows,
  upsertDraft,
} from '@/data/repositories/drafts';
import { getFolderByRole, listFolders, upsertFolder } from '@/data/repositories/folders';
import {
  countUnread,
  deleteMessage,
  findMessageIdHeaderByRemoteUid,
  findRemoteFolderByRemoteUid,
  getMessage,
  getCorrespondence,
  listCorrespondents,
  listSentPlaceholders,
  listSyncedFrom,
  listMailingSenders,
  listMessagesMissingUnsubscribe,
  moveMessageToFolder,
  findMessageByRemoteUid,
  findMessagesByProviderIds,
  listRecentFolderUids,
  setUnsubscribeHeaders,
  type MailingSender,
  getThreadIdByMessageIdHeader,
  listThreadingRows,
  type Correspondence,
  setMessageThreadId,
  listMessagesByThread,
  searchMessages,
  setMessageRead,
  setMessageStarred,
  upsertMessage,
  listNameRows,
  findThreadIdForMail,
} from '@/data/repositories/messages';
import { meaningfulName, NameBook } from '@wouah/core/names';
import {
  deleteRule as deleteRuleRow,
  listRules as listRulesRepo,
  setRuleEnabled as setRuleEnabledRow,
  upsertRule,
} from '@/data/repositories/rules';
import {
  deleteEmptyThreads,
  getThread,
  countByCategory,
  countThreadSummaries,
  isThreadSpam,
  listThreadSummaries,
  recomputeThreadAggregates,
  type ConversationCounts,
  setThreadArchived as setThreadArchivedRow,
  setThreadPinned as setThreadPinnedRow,
  type ListThreadSummariesOptions,
  upsertThread,
} from '@/data/repositories/threads';
import {
  deleteSetting,
  getAllSettings,
  getSetting,
  setSetting,
  setSettings,
} from '@/data/repositories/settings';
import type {
  Account,
  Attachment,
  Draft,
  MailCategory,
  Message,
  NotificationRule,
  ProviderId,
  ThreadSummary,
} from '@wouah/core/models';
import { isNoReplyAddress, type ContactSuggestion } from '@wouah/core/contacts';
import { parseListUnsubscribe } from '@wouah/core/html-privacy';
import { createId } from '@wouah/core/ids';
import { findSentEcho, SENT_ECHO_WINDOW_MS } from '@wouah/core/sent-echo';
import { groupTrashed } from '@wouah/core/trash-groups';
import {
  disableGmailPush,
  enableGmailPush,
  testGmailPush,
  GMAIL_WATCH_RENEW_MS,
  isGmailPushConfigured,
  type GmailPushConfig,
} from '@/realtime/gmail-push';
import { mailbox, MAILBOXES, type MailboxCount, type MailboxId } from '@wouah/core/mailboxes';
import { isSelf, parseAddressList } from '@wouah/core/mime';
import { buildReplyHeaders, type ReplyMode } from '@wouah/core/reply-headers';
import { normalizeSubject } from '@wouah/core/subject';
import {
  computeThreadKey,
  formatMessageId,
  parseMessageIds,
  scopedThreadId,
  threadKeyOf,
} from '@wouah/core/threading';
import type { Notifier } from '@/notifications/notifier';
import { resolveNotification } from '@/notifications/resolve';
import {
  DEFAULT_SETTINGS,
  parseAppSettings,
  serializeAppSettings,
  type AppSettings,
} from '@wouah/core/settings';
import { createDemoProvider, createDemoRules, DEMO_ACCOUNT_ID } from '@/providers/demo/demo-data';
import type {
  MailProvider,
  MailboxCounts,
  OutgoingMessage,
  OAuthTokens,
  RemoteMessage,
  SendResult,
  TokenStore,
} from '@/providers/types';
import { GmailApiProvider } from '@/providers/gmail/gmail-api-provider';
import { fetchGoogleContacts, type ContactDetails } from '@/providers/gmail/google-contacts';
import { createGmailTokenProvider } from '@/providers/gmail/gmail-tokens';
import {
  attachmentCacheSize,
  clearAttachmentCache,
  readFileAsBase64,
  writeAttachmentToCache,
  type AttachmentWriter,
} from '@/services/attachment-files';
import type { MailyoImapNative, PushConfig } from '../../modules/mailyo-imap';
import { buildPushConfig, isRealtimeCapable } from '@/realtime/push-config';
import type { ImapAccountConfig, ImapCredentialStore } from '@/providers/imap/credentials';
import { ImapMailProvider } from '@/providers/imap/imap-provider';
import { ProviderRegistry } from '@/providers/registry';
import {
  localMessageId,
  SyncCancelledError,
  SyncEngine,
  toLocalAttachments,
  type SyncProgress,
} from '@/sync/sync-engine';

const THREADING_VERSION_KEY = 'threading.version';
/** Per account: where the provider's change feed stopped (Gmail historyId). */
const SYNC_CURSOR_KEY = 'sync.changesCursor.';
/** Gmail counters are asked again after this delay (or after a change). */
const SERVER_COUNTS_TTL_MS = 60_000;
/** IMAP: how many recent mails per folder are compared with the server. */
const CHANGES_WINDOW = 300;
const THREADING_VERSION = '2';
// v3 holds Google's letter avatars and contact details; older caches are ignored.
const CONTACT_PHOTOS_KEY = 'contacts.photos.v3';
const CONTACT_PHOTOS_TTL_MS = 12 * 60 * 60 * 1000;

export interface SendMessageInput {
  accountId: string;
  /** Raw recipient field, as typed by the user (comma separated). Ignored for replies. */
  to: string;
  cc?: string;
  subject: string;
  body: string;
  /** Local id of the message being answered; enables reply headers. */
  replyToMessageId?: string;
  mode?: ReplyMode;
  /** Local files picked in the composer. */
  attachments?: PickedAttachment[];
}

export type { FileSearchHit };

const UNSUBSCRIBED_KEY = 'subscriptions.unsubscribed';

export type UnsubscribeResult =
  { kind: 'done' } | { kind: 'open'; url: string } | { kind: 'failed' };

export type { MailingSender };

export interface SaveDraftInput {
  draftId?: string | null;
  accountId: string;
  to: string;
  cc?: string;
  subject: string;
  body: string;
}

/** A file chosen on the device, before it is read and sent. */
export interface PickedAttachment {
  uri: string;
  filename: string;
  mimeType: string;
  sizeBytes: number;
}

export interface ConnectImapAccountInput {
  emailAddress: string;
  displayName?: string;
  config: ImapAccountConfig;
}

export interface ConnectOAuthAccountInput {
  emailAddress: string;
  displayName?: string;
  provider?: ProviderId;
  tokens: OAuthTokens;
}

export interface TrashedMail {
  accountId: string;
  accountAddress: string;
  senderDisplayName: string;
  remote: RemoteMessage;
}

/** Trashed mails of one conversation, shown as one row in the « Corbeille ». */
export interface TrashedConversation {
  key: string;
  accountId: string;
  accountAddress: string;
  /** Who the conversation is with (latest message not sent by the account). */
  displayName: string;
  senderAddress: string;
  subject: string;
  preview: string;
  receivedAt: number;
  /** Oldest first. */
  items: TrashedMail[];
}

export interface MailServiceOptions {
  db: Database;
  registry?: ProviderRegistry;
  notifier?: Notifier;
  /** Secure storage for OAuth tokens; omit in tests that do not connect accounts. */
  tokenStore?: TokenStore;
  /** Google OAuth client id, needed to refresh Gmail access tokens. */
  gmailClientId?: string;
  /** Relay + Pub/Sub topic for instant Gmail (see realtime/gmail-push.ts). */
  gmailPush?: GmailPushConfig;
  /** HTTP client for provider APIs; defaults to the global `fetch` (tests inject one). */
  fetchImpl?: typeof fetch;
  now?: () => number;
  fetchLimit?: number;
  /** Cap of the first sync of a folder (the last 30 days otherwise). */
  initialLimit?: number;
  /** Stores downloaded attachment bytes; defaults to the app cache directory. */
  attachmentWriter?: AttachmentWriter;
  /** IMAP settings + passwords (secure storage); omit where IMAP is not used. */
  imapCredentials?: ImapCredentialStore;
  /** Native IMAP/SMTP client loader (Android module); injected in tests. */
  imapNative?: () => MailyoImapNative;
  /** Reads a picked local file as base64; defaults to expo-file-system. */
  attachmentReader?: (uri: string) => Promise<string>;
}

/** Longest wait for Google to revoke the token when signing out. */
const REVOKE_TIMEOUT_MS = 5000;
/** Longest wait for a running sync to stop before an account's data is deleted. */
const SIGN_OUT_SYNC_WAIT_MS = 2500;

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

export class MailService {
  private readonly db: Database;
  private readonly registry: ProviderRegistry;
  private readonly notifier: Notifier | null;
  private readonly tokenStore: TokenStore | null;
  private readonly gmailClientId: string;
  private readonly gmailPush: GmailPushConfig | null;
  /** This phone's FCM token, once known (used to unregister on sign-out). */
  private fcmToken: string | null = null;
  /** When `users.watch` last succeeded, per account. */
  private readonly gmailWatchedAt = new Map<string, number>();
  /** Last problem setting up instant Gmail (shown in Settings), null when fine. */
  private gmailPushError: string | null = null;
  private readonly fetchImpl: typeof fetch | undefined;
  private readonly now: () => number;
  private readonly fetchLimit: number;
  private readonly initialLimit: number | undefined;
  private readonly attachmentWriter: AttachmentWriter;
  private readonly attachmentReader: (uri: string) => Promise<string>;
  private readonly imapCredentials: ImapCredentialStore | null;
  private readonly imapNative: (() => MailyoImapNative) | null;
  private settings: AppSettings = DEFAULT_SETTINGS;
  private contactPhotos = new Map<string, string>();
  private contactDetails = new Map<string, ContactDetails>();
  private contactPhotosFetchedAt = 0;
  private connectQueue: Promise<unknown> = Promise.resolve();
  /** When the app last came on screen; null while it is in the background. */
  private foregroundSince: number | null = null;
  /** Best known name per address (see domain/names). */
  private nameBook = new NameBook();

  constructor(options: MailServiceOptions) {
    this.db = options.db;
    this.registry = options.registry ?? new ProviderRegistry();
    this.notifier = options.notifier ?? null;
    this.tokenStore = options.tokenStore ?? null;
    this.gmailClientId = options.gmailClientId ?? '';
    this.gmailPush = isGmailPushConfigured(options.gmailPush) ? options.gmailPush! : null;
    this.fetchImpl = options.fetchImpl;
    this.now = options.now ?? (() => Date.now());
    this.fetchLimit = options.fetchLimit ?? 50;
    this.initialLimit = options.initialLimit;
    this.attachmentWriter = options.attachmentWriter ?? writeAttachmentToCache;
    this.attachmentReader = options.attachmentReader ?? readFileAsBase64;
    this.imapCredentials = options.imapCredentials ?? null;
    this.imapNative = options.imapNative ?? null;
  }

  /**
   * Load persisted preferences, re-create an in-memory provider for every known
   * account (providers are not persisted), then run a first synchronisation.
   * Does not create any account: that is the onboarding screen's job.
   */
  async initialize(): Promise<void> {
    await this.loadState();
    await this.syncAll();
  }

  /** Load persisted preferences and register providers, without touching the network. */
  async loadState(): Promise<void> {
    const rawSettings = await getAllSettings(this.db);
    this.settings = parseAppSettings(rawSettings);
    this.loadContactPhotoCache(rawSettings[CONTACT_PHOTOS_KEY]);
    await this.refreshNames();
    await this.removeDuplicateAccounts();
    if (rawSettings[THREADING_VERSION_KEY] !== THREADING_VERSION) {
      await this.rethreadStoredMail();
      await setSetting(this.db, THREADING_VERSION_KEY, THREADING_VERSION);
    }

    const accounts = await listAccounts(this.db);
    for (const account of accounts) {
      if (this.registry.get(account.id)) {
        continue;
      }
      const provider = this.createProviderFor(account);
      if (provider) {
        this.registry.register(account.id, provider);
      }
    }
  }

  /** Create the built-in demo account, then load and synchronise it. */
  async connectDemo(): Promise<Account> {
    const demo = createDemoProvider(this.now());
    await insertAccount(this.db, demo.account);
    for (const folder of demo.folders) {
      await upsertFolder(this.db, folder);
    }
    for (const rule of createDemoRules(demo.account.id)) {
      await upsertRule(this.db, rule);
    }
    this.registry.register(demo.account.id, demo.provider);
    await this.syncAll();
    return demo.account;
  }

  /**
   * On screen, the app notifies the mail its own syncs bring in. In the
   * background, accounts watched by « Notifications instantanées » are notified
   * by the native service, the app stays quiet so nothing rings twice.
   */
  setAppForeground(foreground: boolean): void {
    if (!foreground) {
      this.foregroundSince = null;
    } else if (this.foregroundSince === null) {
      this.foregroundSince = this.now();
    }
  }

  /** Configuration for the real-time service (empty account list when it is off). */
  async getPushConfig(): Promise<PushConfig> {
    const credentials = this.imapCredentials;
    const tokens = this.tokenStore;
    return buildPushConfig({
      accounts: await listAccounts(this.db),
      settings: this.settings,
      loadImapConfig: (id) => (credentials ? credentials.load(id) : Promise.resolve(null)),
      loadTokens: (id) => (tokens ? tokens.load(id) : Promise.resolve(null)),
      gmailClientId: this.gmailClientId,
    });
  }

  /** Instant Gmail is set up in this build (relay URL and topic configured). */
  isGmailPushConfigured(): boolean {
    return this.gmailPush !== null;
  }

  /** Where instant Gmail stands, for Settings. */
  gmailPushState(): { fcmToken: boolean; error: string | null } {
    return { fcmToken: this.fcmToken !== null, error: this.gmailPushError };
  }

  reportGmailPushError(message: string | null): void {
    this.gmailPushError = message;
  }

  /** Ask the relay to push to this phone in `delaySeconds` (Settings › Tester). */
  async testGmailPush(delaySeconds = 15): Promise<void> {
    const config = this.gmailPush;
    if (!config) throw new Error('Relais non configuré dans cette version.');
    if (!this.fcmToken) throw new Error('Jeton push Firebase indisponible sur ce téléphone.');
    if (!this.tokenStore || !this.gmailClientId) throw new Error('Aucun compte Gmail.');
    const account = (await listAccounts(this.db)).find(
      (a) => a.provider === 'gmail' && a.authType === 'oauth',
    );
    if (!account) throw new Error('Aucun compte Gmail connecté.');
    const accessToken = await createGmailTokenProvider({
      accountId: account.id,
      clientId: this.gmailClientId,
      tokenStore: this.tokenStore,
      now: this.now,
      fetchImpl: this.fetchImpl,
    })();
    await testGmailPush(
      { email: account.emailAddress, accessToken },
      this.fcmToken,
      config,
      delaySeconds,
      this.fetchImpl,
    );
  }

  /**
   * Instant Gmail: ask Gmail to push inbox changes to the relay and register
   * this phone for each Gmail account. Renewed daily (Gmail's watch lasts 7
   * days). Returns the addresses now covered.
   */
  async refreshGmailPush(fcmToken: string, force = false): Promise<string[]> {
    this.fcmToken = fcmToken;
    const config = this.gmailPush;
    if (!config || !this.tokenStore || !this.gmailClientId) return [];
    const covered: string[] = [];
    for (const account of await listAccounts(this.db)) {
      if (account.provider !== 'gmail' || account.authType !== 'oauth' || !account.syncEnabled) {
        continue;
      }
      const last = this.gmailWatchedAt.get(account.id) ?? 0;
      if (!force && this.now() - last < GMAIL_WATCH_RENEW_MS) {
        covered.push(account.emailAddress);
        continue;
      }
      try {
        const accessToken = await createGmailTokenProvider({
          accountId: account.id,
          clientId: this.gmailClientId,
          tokenStore: this.tokenStore,
          now: this.now,
          fetchImpl: this.fetchImpl,
        })();
        await enableGmailPush(
          { email: account.emailAddress, accessToken },
          fcmToken,
          config,
          this.fetchImpl,
        );
        this.gmailWatchedAt.set(account.id, this.now());
        covered.push(account.emailAddress);
        this.gmailPushError = null;
      } catch (cause) {
        const message = cause instanceof Error ? cause.message : String(cause);
        this.gmailPushError = `${account.emailAddress} : ${message}`;
        console.warn(`[MailService] instant Gmail failed for ${account.emailAddress}`, cause);
      }
    }
    return covered;
  }

  async listAccounts(): Promise<Account[]> {
    return listAccounts(this.db);
  }

  getSettings(): AppSettings {
    return this.settings;
  }

  /** Cached Google image for an address (real photo or Google's letter avatar). */
  getContactPhoto(emailAddress: string | null | undefined): string | undefined {
    return emailAddress ? this.contactPhotos.get(emailAddress.toLowerCase()) : undefined;
  }

  /** What Google knows about an address, if it is among the user's contacts. */
  getContactDetails(emailAddress: string): ContactDetails | undefined {
    return this.contactDetails.get(emailAddress.toLowerCase());
  }

  /** How much mail was exchanged with an address, across all accounts. */
  /**
   * Recipient suggestions: everyone mail was exchanged with (most recent
   * first), then saved Google contacts never written to. Names prefer the
   * saved contact name.
   */
  async listContacts(): Promise<ContactSuggestion[]> {
    const accounts = await listAccounts(this.db);
    const correspondents = await listCorrespondents(
      this.db,
      accounts.map((account) => account.emailAddress),
    );
    const seen = new Set<string>();
    // No-reply senders cannot be written to: never suggest them.
    const result: ContactSuggestion[] = correspondents
      .filter((c) => !isNoReplyAddress(c.address))
      .map((c) => {
        seen.add(c.address.toLowerCase());
        return {
          name: this.displayName(c.address, c.name),
          address: c.address,
          count: c.count,
          lastAt: c.lastAt,
        };
      });
    for (const [address, details] of this.contactDetails) {
      if (!seen.has(address) && details.saved && !isNoReplyAddress(address)) {
        result.push({ name: details.name ?? '', address, count: 0, lastAt: null });
      }
    }
    return result;
  }

  async getCorrespondence(emailAddress: string): Promise<Correspondence> {
    return getCorrespondence(this.db, emailAddress);
  }

  private loadContactPhotoCache(raw: string | undefined): void {
    if (!raw) {
      return;
    }
    try {
      const parsed = JSON.parse(raw) as {
        fetchedAt?: number;
        photos?: Record<string, string>;
        details?: Record<string, ContactDetails>;
      };
      this.contactPhotos = new Map(Object.entries(parsed.photos ?? {}));
      this.contactDetails = new Map(Object.entries(parsed.details ?? {}));
      this.contactPhotosFetchedAt = parsed.fetchedAt ?? 0;
    } catch {
      this.contactPhotos = new Map();
      this.contactDetails = new Map();
    }
  }

  /**
   * Refresh contact photos from Google for every Gmail account. Resolves true when
   * the cache changed. Failures (e.g. account authorised before the contacts
   * scopes were added) keep the current cache.
   */
  async refreshContactPhotos(force = false): Promise<boolean> {
    const fresh =
      this.contactPhotos.size > 0 &&
      this.now() - this.contactPhotosFetchedAt < CONTACT_PHOTOS_TTL_MS;
    if (!force && fresh) {
      return false;
    }
    if (!this.tokenStore || !this.gmailClientId) {
      return false;
    }
    const accounts = (await listAccounts(this.db)).filter(
      (account) => account.provider === 'gmail' && account.authType === 'oauth',
    );
    const merged = new Map<string, string>();
    const mergedDetails = new Map<string, ContactDetails>();
    let succeeded = false;
    for (const account of accounts) {
      try {
        const { photos, details } = await fetchGoogleContacts(
          account.emailAddress,
          createGmailTokenProvider({
            accountId: account.id,
            clientId: this.gmailClientId,
            tokenStore: this.tokenStore,
            now: this.now,
            fetchImpl: this.fetchImpl,
          }),
          this.fetchImpl,
        );
        photos.forEach((url, email) => merged.set(email, url));
        details.forEach((detail, email) => mergedDetails.set(email, detail));
        succeeded = true;
      } catch (cause) {
        console.warn(`[MailService] contact photos failed for ${account.emailAddress}`, cause);
      }
    }
    if (!succeeded) {
      return false;
    }
    this.contactPhotos = merged;
    this.contactDetails = mergedDetails;
    this.contactPhotosFetchedAt = this.now();
    await setSetting(
      this.db,
      CONTACT_PHOTOS_KEY,
      JSON.stringify({
        fetchedAt: this.contactPhotosFetchedAt,
        photos: Object.fromEntries(merged),
        details: Object.fromEntries(mergedDetails),
      }),
    );
    return true;
  }

  /** Merge a patch into the persisted preferences and keep the in-memory copy in sync. */
  async updateSettings(patch: Partial<AppSettings>): Promise<AppSettings> {
    const next: AppSettings = { ...this.settings, ...patch };
    await setSettings(this.db, serializeAppSettings(next));
    this.settings = next;
    return next;
  }

  /**
   * Create an account from a successful OAuth authorisation, persist its tokens
   * in the secure store and return it. Real IMAP/SMTP adapters are still Phase 0
   * work, so the account exists and is manageable, but no provider is registered
   * yet and synchronisation simply skips it.
   */
  connectOAuthAccount(input: ConnectOAuthAccountInput): Promise<Account> {
    // Serialised: two overlapping authorisations would both miss the existing
    // account and insert duplicates.
    const run = this.connectQueue.then(() => this.connectOAuthAccountNow(input));
    this.connectQueue = run.catch(() => undefined);
    return run;
  }

  /**
   * Keep a single account per provider + address, preferring one whose tokens
   * are still stored. Duplicates (and their copied mail) are deleted.
   */
  private async removeDuplicateAccounts(): Promise<void> {
    const groups = new Map<string, Account[]>();
    for (const account of await listAccounts(this.db)) {
      const key = `${account.provider}:${account.emailAddress.toLowerCase()}`;
      groups.set(key, [...(groups.get(key) ?? []), account]);
    }
    for (const accounts of groups.values()) {
      if (accounts.length < 2) {
        continue;
      }
      let keep = accounts[0];
      if (this.tokenStore) {
        for (const candidate of accounts) {
          if (await this.tokenStore.load(candidate.id)) {
            keep = candidate;
            break;
          }
        }
      }
      for (const duplicate of accounts) {
        if (duplicate.id !== keep.id) {
          await this.deleteAccountData(duplicate.id);
        }
      }
    }
  }

  /**
   * Recompute every stored message's conversation with the current threading
   * rules, merging conversations that an older version split apart.
   */
  async rethreadStoredMail(): Promise<void> {
    for (const account of await listAccounts(this.db)) {
      const rows = await listThreadingRows(this.db, account.id);
      const known = new Map<string, string>();
      const touched = new Set<string>();
      for (const row of rows) {
        const key = computeThreadKey(row, known);
        const threadId = scopedThreadId(account.id, key);
        for (const id of parseMessageIds(row.messageIdHeader)) {
          known.set(id, key);
        }
        if (threadId === row.threadId) {
          continue;
        }
        if (!(await getThread(this.db, threadId))) {
          const previous = await getThread(this.db, row.threadId);
          await upsertThread(this.db, {
            id: threadId,
            accountId: account.id,
            normalizedSubject: normalizeSubject(row.subject),
            lastMessageAt: 0,
            unreadCount: 0,
            isPinned: previous?.isPinned ?? false,
            isArchived: previous?.isArchived ?? false,
          });
        }
        await setMessageThreadId(this.db, row.id, threadId);
        touched.add(threadId);
      }
      for (const threadId of touched) {
        await recomputeThreadAggregates(this.db, threadId);
      }
      await deleteEmptyThreads(this.db, account.id);
    }
  }

  private async connectOAuthAccountNow(input: ConnectOAuthAccountInput): Promise<Account> {
    const provider = input.provider ?? 'gmail';
    // Re-authorising an address already connected refreshes its tokens instead
    // of creating a duplicate account.
    const existing = (await listAccounts(this.db)).find(
      (candidate) =>
        candidate.provider === provider &&
        candidate.emailAddress.toLowerCase() === input.emailAddress.toLowerCase(),
    );
    if (existing) {
      if (this.tokenStore) {
        await this.tokenStore.save(existing.id, input.tokens);
      }
      if (!this.registry.get(existing.id)) {
        const restored = this.createProviderFor(existing);
        if (restored) {
          this.registry.register(existing.id, restored);
        }
      }
      return existing;
    }

    const account: Account = {
      id: createId('account'),
      provider,
      emailAddress: input.emailAddress,
      displayName: input.displayName ?? input.emailAddress,
      authType: 'oauth',
      syncEnabled: true,
      lastSyncAt: null,
      syncStatus: 'idle',
      createdAt: this.now(),
    };
    await insertAccount(this.db, account);
    if (this.tokenStore) {
      await this.tokenStore.save(account.id, input.tokens);
    }
    const mailProvider = this.createProviderFor(account);
    if (mailProvider) {
      this.registry.register(account.id, mailProvider);
    }
    return account;
  }

  /**
   * Rebuild the in-memory provider for a known account: the demo data set, or
   * the Gmail REST API for OAuth Gmail accounts. Anything else (e.g. password
   * IMAP, still unimplemented) returns `null` so synchronisation skips it.
   */
  private createProviderFor(account: Account): MailProvider | null {
    if (account.id === DEMO_ACCOUNT_ID) {
      return createDemoProvider(this.now()).provider;
    }
    if (
      account.provider === 'gmail' &&
      account.authType === 'oauth' &&
      this.tokenStore &&
      this.gmailClientId
    ) {
      return new GmailApiProvider({
        emailAddress: account.emailAddress,
        getAccessToken: createGmailTokenProvider({
          accountId: account.id,
          clientId: this.gmailClientId,
          tokenStore: this.tokenStore,
          now: this.now,
          fetchImpl: this.fetchImpl,
        }),
        lookupMessageIdHeader: (remoteUid) =>
          findMessageIdHeaderByRemoteUid(this.db, account.id, remoteUid),
        fetchImpl: this.fetchImpl,
      });
    }
    if (account.provider === 'imap' && this.imapCredentials && this.imapNative) {
      const credentials = this.imapCredentials;
      return new ImapMailProvider({
        emailAddress: account.emailAddress,
        loadConfig: () => credentials.load(account.id),
        native: this.imapNative,
        lookupFolder: (remoteUid) => findRemoteFolderByRemoteUid(this.db, account.id, remoteUid),
      });
    }
    return null;
  }

  /**
   * Add an IMAP account (Yahoo, iCloud, Orange…): the servers are tested with
   * the given password first, then the settings go to secure storage.
   */
  async connectImapAccount(input: ConnectImapAccountInput): Promise<Account> {
    if (!this.imapCredentials || !this.imapNative) {
      throw new Error('IMAP indisponible sur cet appareil.');
    }
    const auth = { username: input.config.username, password: input.config.password };
    await this.imapNative().testConnection(
      { ...input.config.imap, ...auth },
      { ...input.config.smtp, ...auth },
    );
    const existing = (await listAccounts(this.db)).find(
      (a) =>
        a.provider === 'imap' && a.emailAddress.toLowerCase() === input.emailAddress.toLowerCase(),
    );
    const account: Account = existing ?? {
      id: createId('account'),
      provider: 'imap',
      emailAddress: input.emailAddress,
      displayName: input.displayName ?? input.emailAddress,
      authType: 'password',
      syncEnabled: true,
      lastSyncAt: null,
      syncStatus: 'idle',
      createdAt: this.now(),
    };
    if (!existing) await insertAccount(this.db, account);
    await this.imapCredentials.save(account.id, input.config);
    const provider = this.createProviderFor(account);
    if (provider) this.registry.register(account.id, provider);
    return account;
  }

  async listConversations(options?: ListThreadSummariesOptions): Promise<ThreadSummary[]> {
    const threads = await listThreadSummaries(this.db, { includeArchived: false, ...options });
    return threads.map((thread) => this.withContactName(thread));
  }

  /**
   * Infinite scroll: fetch one more page of older inbox mail for every account
   * whose provider can page backwards. Resolves `false` once nothing older
   * exists anywhere, so the list can stop asking.
   */
  async loadOlderConversations(pageSize = 30): Promise<boolean> {
    let fetched = 0;
    for (const account of await listAccounts(this.db)) {
      const provider = this.registry.get(account.id);
      if (!provider?.fetchOlderMessages) {
        continue;
      }
      const inbox = await getFolderByRole(this.db, account.id, 'inbox');
      if (!inbox) {
        continue;
      }
      const engine = new SyncEngine({ db: this.db, provider, now: this.now });
      try {
        fetched += await engine.loadOlder(account, inbox, pageSize);
      } catch (error) {
        console.warn(`[MailService] loading older mail failed for ${account.emailAddress}`, error);
      }
    }
    return fetched > 0;
  }

  /**
   * Mail in the trash of every account, newest first. Read live from the
   * server (deleted mail is not kept on the phone).
   */
  async listTrash(limitPerAccount = 50): Promise<TrashedMail[]> {
    const result: TrashedMail[] = [];
    for (const account of await listAccounts(this.db)) {
      const provider = this.registry.get(account.id);
      if (!provider?.listTrash) continue;
      try {
        for (const remote of await provider.listTrash(limitPerAccount)) {
          result.push({
            accountId: account.id,
            accountAddress: account.emailAddress,
            senderDisplayName:
              this.displayName(remote.senderAddress, remote.senderName) || remote.senderAddress,
            remote,
          });
        }
      } catch (error) {
        console.warn(`[MailService] trash unavailable for ${account.emailAddress}`, error);
      }
    }
    return result.sort((a, b) => b.remote.receivedAt - a.remote.receivedAt);
  }

  /** The trash grouped into conversations, most recent first. */
  async listTrashConversations(limitPerAccount = 50): Promise<TrashedConversation[]> {
    const items = await this.listTrash(limitPerAccount);
    return groupTrashed(items).map((group) => {
      const own = group.latest.accountAddress.toLowerCase();
      const counterpart =
        [...group.items].reverse().find((i) => i.remote.senderAddress.toLowerCase() !== own) ??
        group.latest;
      return {
        key: group.key,
        accountId: group.accountId,
        accountAddress: group.latest.accountAddress,
        displayName: counterpart.senderDisplayName,
        senderAddress: counterpart.remote.senderAddress,
        subject: group.latest.remote.subject,
        preview: group.latest.remote.bodyText.replace(/\s+/g, ' ').trim(),
        receivedAt: group.latest.remote.receivedAt,
        items: group.items,
      };
    });
  }

  /** Which accounts' trash can be emptied from the app (not Gmail's). */
  async emptyTrashSupport(): Promise<{ supported: string[]; unsupported: string[] }> {
    const supported: string[] = [];
    const unsupported: string[] = [];
    for (const account of await listAccounts(this.db)) {
      const provider = this.registry.get(account.id);
      if (!provider?.listTrash) continue;
      (provider.emptyTrash ? supported : unsupported).push(account.emailAddress);
    }
    return { supported, unsupported };
  }

  /**
   * « Vider la corbeille »: deletes for good what the providers allow. Gmail
   * does not (Wouah Mail's Gmail access can move mail to the trash, not erase
   * it): those addresses are returned so the screen can explain.
   */
  async emptyTrash(): Promise<{ deleted: number; unsupported: string[] }> {
    let deleted = 0;
    const unsupported: string[] = [];
    for (const account of await listAccounts(this.db)) {
      const provider = this.registry.get(account.id);
      if (!provider?.listTrash) continue;
      if (!provider.emptyTrash) {
        unsupported.push(account.emailAddress);
        continue;
      }
      deleted += await provider.emptyTrash();
    }
    return { deleted, unsupported };
  }

  /** Restore every mail of a trashed conversation; it comes back as one conversation. */
  async restoreTrashConversation(conversation: TrashedConversation): Promise<void> {
    for (const item of conversation.items) {
      await this.restoreFromTrash(item);
    }
  }

  /** Put a trashed mail back in the inbox; it reappears in its conversation. */
  async restoreFromTrash(item: TrashedMail): Promise<void> {
    const provider = this.registry.get(item.accountId);
    const account = (await listAccounts(this.db)).find((a) => a.id === item.accountId);
    if (!provider?.restoreFromTrash || !account) {
      throw new Error('Restauration impossible pour ce compte.');
    }
    const toStore = await provider.restoreFromTrash(item.remote);
    if (toStore) {
      const folders = await listFolders(this.db, account.id);
      const folder = folders.find((f) => f.remoteFolderId === toStore.folderRemoteId);
      if (folder) {
        const engine = new SyncEngine({ db: this.db, provider, now: this.now });
        await engine.storeMessages(account, folder, [toStore]);
        await this.refreshNames();
      }
    }
  }

  async setThreadPinned(threadId: string, pinned: boolean): Promise<void> {
    await setThreadPinnedRow(this.db, threadId, pinned);
  }

  /** Star or unstar every message of a thread (the list's "Favori" action). */
  async setThreadStarred(threadId: string, starred: boolean): Promise<void> {
    for (const message of await listMessagesByThread(this.db, threadId)) {
      if (message.isStarred !== starred) {
        await this.toggleStar(message.id, starred);
      }
    }
  }

  async getAccountById(accountId: string): Promise<Account | null> {
    return getAccount(this.db, accountId);
  }

  async unreadCount(): Promise<number> {
    return countUnread(this.db);
  }

  /** Sync every account, present notifications for genuinely new messages. */
  /**
   * Synchronise every account. `onProgress` receives the overall ratio (0..1)
   * and the number of messages stored so far, so screens can show a progress
   * ring and refresh the list while the first sync is still running.
   */
  syncAll(onProgress?: (progress: SyncProgress) => void): Promise<void> {
    // One run at a time: a second caller joins the run in progress and also
    // receives its progress.
    if (onProgress) this.syncListeners.add(onProgress);
    if (!this.syncRun) {
      this.syncRun = this.runSyncAll((progress) => {
        for (const listener of this.syncListeners) listener(progress);
      })
        .then(() => this.removeSentEchoes())
        .then(() => this.refreshNames())
        .finally(() => {
          this.syncRun = null;
          this.syncListeners.clear();
        });
    }
    return this.syncRun;
  }

  /**
   * Drop local copies of sent mail whose server copy is already stored (left
   * over from before echoes were matched at sync time). Cheap: only rows
   * without a server UID are considered.
   */
  async removeSentEchoes(): Promise<number> {
    let removed = 0;
    for (const account of await listAccounts(this.db)) {
      // Conversations emptied by a deletion (older versions left them archived).
      await deleteEmptyThreads(this.db, account.id);
      const placeholders = await listSentPlaceholders(this.db, account.id, account.emailAddress);
      if (placeholders.length === 0) continue;
      const oldest = Math.min(...placeholders.map((p) => p.receivedAt)) - SENT_ECHO_WINDOW_MS;
      const synced = await listSyncedFrom(this.db, account.id, account.emailAddress, oldest);
      const pending = [...placeholders];
      const touched = new Set<string>();
      for (const remote of synced) {
        const index = findSentEcho(pending, remote);
        if (index < 0) continue;
        const [echo] = pending.splice(index, 1);
        if (echo.id === remote.id) continue;
        await deleteMessage(this.db, echo.id);
        touched.add(echo.threadId);
        removed += 1;
      }
      for (const threadId of touched) await recomputeThreadAggregates(this.db, threadId);
    }
    return removed;
  }

  private syncRun: Promise<void> | null = null;
  /** Unread counters given by the provider (Gmail), per account. */
  private readonly serverCounts = new Map<string, MailboxCounts>();
  private readonly serverCountsAt = new Map<string, number>();
  /** Accounts being signed out: their sync stops and writes nothing more. */
  private readonly removing = new Set<string>();
  private readonly syncListeners = new Set<(progress: SyncProgress) => void>();

  private async runSyncAll(onProgress: (progress: SyncProgress) => void): Promise<void> {
    const accounts = (await listAccounts(this.db)).filter((a) => a.syncEnabled);
    let storedBefore = 0;
    for (const [index, account] of accounts.entries()) {
      if (!account.syncEnabled) {
        continue;
      }
      const provider = this.registry.get(account.id);
      if (!provider) {
        continue;
      }
      const engine = new SyncEngine({
        db: this.db,
        provider,
        now: this.now,
        fetchLimit: this.fetchLimit,
        initialLimit: this.initialLimit,
        isCancelled: () => this.removing.has(account.id),
        onProgress: (progress) =>
          onProgress({
            ratio: (index + progress.ratio) / accounts.length,
            stored: storedBefore + progress.stored,
          }),
      });
      try {
        const result = await engine.syncAccount(account);
        storedBefore += result.fetchedCount;
        const changed = await this.applyRemoteChanges(account, provider);
        if (changed > 0 || result.added.length > 0) this.serverCountsAt.delete(account.id);
        await this.refreshServerCounts(account, provider);
        if (!this.removing.has(account.id)) await this.notifyIncoming(account, result.added);
      } catch (error) {
        if (error instanceof SyncCancelledError) continue;
        // One unreachable account (offline, expired token) must not block the
        // others nor app start-up; the engine already flagged it `error`.
        console.warn(`[MailService] sync failed for ${account.emailAddress}`, error);
      }
    }
    if (this.settings.offlineStarredAttachments) {
      await this.downloadStarredAttachments();
    }
  }

  /**
   * Changes made elsewhere (Gmail on the web, another phone): read, starred,
   * deleted, spam, archived. Applied to the local copy; a conversation read
   * elsewhere loses its notification here too. Never fails the sync.
   */
  async applyRemoteChanges(account: Account, provider: MailProvider): Promise<number> {
    if (!provider.fetchChanges || this.removing.has(account.id)) return 0;
    const cursorKey = `${SYNC_CURSOR_KEY}${account.id}`;
    try {
      const folders = await listFolders(this.db, account.id);
      const byRemoteId = new Map(folders.map((folder) => [folder.remoteFolderId, folder]));
      const inbox = folders.find((folder) => folder.role === 'inbox') ?? null;
      const spam = folders.find((folder) => folder.role === 'spam') ?? null;
      const compared =
        provider.id === 'gmail'
          ? []
          : await Promise.all(
              folders.map(async (folder) => ({
                folderRemoteId: folder.remoteFolderId,
                uids: await listRecentFolderUids(this.db, folder.id, CHANGES_WINDOW),
              })),
            );
      const { cursor, changes } = await provider.fetchChanges({
        cursor: await getSetting(this.db, cursorKey),
        folders: compared,
      });
      if (this.removing.has(account.id)) return 0;

      const byProviderId = new Map<string, Message[]>();
      const providerIds = changes.flatMap((c) =>
        c.providerMessageId ? [c.providerMessageId] : [],
      );
      for (const message of await findMessagesByProviderIds(this.db, account.id, providerIds)) {
        const key = message.providerMessageId ?? '';
        byProviderId.set(key, [...(byProviderId.get(key) ?? []), message]);
      }

      const touched = new Set<string>();
      const readThreads = new Set<string>();
      let applied = 0;
      for (const change of changes) {
        let targets: Message[] = [];
        if (change.providerMessageId) {
          targets = byProviderId.get(change.providerMessageId) ?? [];
        } else if (change.folderRemoteId && change.remoteUid !== undefined) {
          const folder = byRemoteId.get(change.folderRemoteId);
          const found = folder
            ? await findMessageByRemoteUid(this.db, account.id, folder.id, change.remoteUid)
            : null;
          targets = found ? [found] : [];
        }
        for (const message of targets) {
          if (message.syncState === 'pending') continue; // our own change is on its way
          if (change.removed) {
            await deleteMessage(this.db, message.id);
            touched.add(message.threadId);
            applied += 1;
            continue;
          }
          if (change.spam === true && spam && message.folderId !== spam.id) {
            await moveMessageToFolder(this.db, message.id, spam.id);
            touched.add(message.threadId);
            applied += 1;
          } else if (
            change.spam === false &&
            change.inInbox === true &&
            inbox &&
            spam &&
            message.folderId === spam.id
          ) {
            await moveMessageToFolder(this.db, message.id, inbox.id);
            touched.add(message.threadId);
            applied += 1;
          }
          if (change.isRead !== undefined && change.isRead !== message.isRead) {
            await setMessageRead(this.db, message.id, change.isRead);
            touched.add(message.threadId);
            if (change.isRead) readThreads.add(message.threadId);
            applied += 1;
          }
          if (change.isStarred !== undefined && change.isStarred !== message.isStarred) {
            await setMessageStarred(this.db, message.id, change.isStarred);
            touched.add(message.threadId);
            applied += 1;
          }
          if (change.inInbox !== undefined && inbox && message.folderId === inbox.id) {
            // Archived (or moved back) in Gmail: the conversation follows.
            const thread = await getThread(this.db, message.threadId);
            if (thread && thread.isArchived === change.inInbox) {
              await setThreadArchivedRow(this.db, message.threadId, !change.inInbox);
              touched.add(message.threadId);
              applied += 1;
            }
          }
        }
      }
      for (const threadId of touched) await recomputeThreadAggregates(this.db, threadId);
      if (touched.size > 0) await deleteEmptyThreads(this.db, account.id);
      // Read elsewhere: its notification leaves this phone too.
      for (const threadId of readThreads) {
        const thread = await getThread(this.db, threadId);
        if (!thread || thread.unreadCount === 0) {
          await this.notifier?.dismissThread(
            threadId,
            await listMessagesByThread(this.db, threadId),
          );
        }
      }
      if (cursor) await setSetting(this.db, cursorKey, cursor);
      return applied;
    } catch (error) {
      console.warn(`[MailService] remote changes unavailable for ${account.emailAddress}`, error);
      return 0;
    }
  }

  /** Fetch a thread and mark it read as a side effect of opening it. */
  async openThread(threadId: string): Promise<Message[]> {
    const messages = await listMessagesByThread(this.db, threadId);
    await this.markThreadRead(threadId, true);
    // A mail without a display name borrows the one the person uses elsewhere.
    return messages.map((message) =>
      meaningfulName(message.senderName, message.senderAddress)
        ? message
        : { ...message, senderName: this.displayName(message.senderAddress) },
    );
  }

  /**
   * Name to show for an address: saved contact, then the person's own From
   * name, then `headerName`, then To/Cc names, then Google « other contacts ».
   * Empty when nothing is known (callers show the address).
   */
  displayName(address: string, headerName?: string | null): string {
    const details = this.contactDetails.get(address.toLowerCase());
    return this.nameBook.resolve(address, {
      headerName,
      savedName: details?.saved ? details.name : null,
      otherName: details && !details.saved ? details.name : null,
    });
  }

  /**
   * The conversation a notification points to: the thread of the mail
   * (Message-ID), else the latest conversation with its sender.
   */
  async findThreadForNotification(input: {
    accountId?: string | null;
    messageIdHeader?: string | null;
    from?: string | null;
  }): Promise<string | null> {
    return findThreadIdForMail(this.db, input);
  }

  private withContactName(thread: ThreadSummary): ThreadSummary {
    const name = this.displayName(thread.contact.address, thread.contact.name);
    return name === thread.contact.name
      ? thread
      : { ...thread, contact: { ...thread.contact, name } };
  }

  private async refreshNames(): Promise<void> {
    this.nameBook = NameBook.fromRows(await listNameRows(this.db));
  }

  /** Attachments of a conversation, grouped by message id. */
  async getThreadAttachments(threadId: string): Promise<Record<string, Attachment[]>> {
    await this.backfillThreadAttachments(threadId);
    const grouped: Record<string, Attachment[]> = {};
    for (const attachment of await listAttachmentsByThread(this.db, threadId)) {
      (grouped[attachment.messageId] ??= []).push(attachment);
    }
    return grouped;
  }

  /**
   * Mails synced before attachments were stored only carry the paperclip flag:
   * fetch their attachment list once, when the conversation is opened.
   */
  private async backfillThreadAttachments(threadId: string): Promise<void> {
    const known = new Set(
      (await listAttachmentsByThread(this.db, threadId)).map((a) => a.messageId),
    );
    for (const message of await listMessagesByThread(this.db, threadId)) {
      if (!message.hasAttachments || known.has(message.id) || message.remoteUid === null) {
        continue;
      }
      const provider = this.registry.get(message.accountId);
      if (!provider?.fetchAttachments) {
        continue;
      }
      try {
        const remote = await provider.fetchAttachments(message.remoteUid);
        await replaceMessageAttachments(
          this.db,
          message.id,
          toLocalAttachments(message.id, remote),
        );
      } catch {
        // Offline or message gone: keep the paperclip only, retry next time.
      }
    }
  }

  /**
   * A URI the UI can display or open. Returns the cached copy when there is
   * one, otherwise downloads the attachment through its provider and caches it.
   */
  async resolveAttachment(attachmentId: string): Promise<Attachment> {
    const attachment = await getAttachment(this.db, attachmentId);
    if (!attachment) {
      throw new Error('Pièce jointe introuvable.');
    }
    if (attachment.localPath) {
      return attachment;
    }
    const message = await getMessage(this.db, attachment.messageId);
    const provider = message ? this.registry.get(message.accountId) : undefined;
    if (!message || message.remoteUid === null || !attachment.remotePartId) {
      throw new Error('Pièce jointe non disponible hors ligne.');
    }
    if (!provider?.downloadAttachment) {
      throw new Error('Ce compte ne permet pas de télécharger les pièces jointes.');
    }
    await setAttachmentState(this.db, attachment.id, 'downloading');
    try {
      const base64 = await provider.downloadAttachment(message.remoteUid, attachment.remotePartId);
      const localPath = await this.attachmentWriter(attachment, base64);
      await setAttachmentDownloaded(this.db, attachment.id, localPath);
      return { ...attachment, localPath, downloadState: 'downloaded' };
    } catch (cause) {
      await setAttachmentState(this.db, attachment.id, 'failed');
      throw cause;
    }
  }

  /** Bytes used by downloaded attachments. */
  attachmentCacheSize(): number {
    try {
      return attachmentCacheSize();
    } catch {
      return 0;
    }
  }

  /** Delete downloaded files and forget their local paths (they are re-fetched on demand). */
  async clearAttachmentCache(): Promise<void> {
    clearAttachmentCache();
    await clearDownloadedAttachmentPaths(this.db);
  }

  /**
   * "Favoris hors ligne": download the attachments of starred mails, within
   * the size limit used for automatic previews (at least 10 Mo).
   */
  async downloadStarredAttachments(): Promise<number> {
    const limit = Math.max(10, this.settings.autoPreviewMaxMb) * 1024 * 1024;
    let downloaded = 0;
    for (const attachment of await listStarredRemoteAttachments(this.db)) {
      if (attachment.sizeBytes > limit) continue;
      try {
        await this.resolveAttachment(attachment.id);
        downloaded += 1;
      } catch {
        // Retried on the next sync.
      }
    }
    return downloaded;
  }

  /** One message and its attachments (forwarding). */
  async getMessageWithAttachments(
    messageId: string,
  ): Promise<{ message: Message; attachments: Attachment[] } | null> {
    const message = await getMessage(this.db, messageId);
    if (!message) return null;
    return { message, attachments: await listAttachmentsByMessage(this.db, messageId) };
  }

  async getThreadMessages(threadId: string): Promise<Message[]> {
    return listMessagesByThread(this.db, threadId);
  }

  async markThreadRead(threadId: string, isRead: boolean): Promise<void> {
    const messages = await listMessagesByThread(this.db, threadId);
    for (const message of messages) {
      if (message.isRead !== isRead) {
        const provider = this.registry.get(message.accountId);
        if (provider && message.remoteUid !== null) {
          try {
            await provider.setRead(message.remoteUid, isRead);
          } catch {
            // Best-effort; the local flag still reflects the user's intent.
          }
        }
        await setMessageRead(this.db, message.id, isRead);
      }
    }
    await recomputeThreadAggregates(this.db, threadId);
    // The Gmail counters are asked again at the next sync.
    if (messages[0]) this.serverCountsAt.delete(messages[0].accountId);
    if (isRead) await this.notifier?.dismissThread(threadId, messages);
  }

  async toggleStar(messageId: string, isStarred: boolean): Promise<void> {
    const message = await getMessage(this.db, messageId);
    if (!message) {
      return;
    }
    const provider = this.registry.get(message.accountId);
    if (provider && message.remoteUid !== null) {
      try {
        await provider.star(message.remoteUid, isStarred);
      } catch {
        // Best-effort; the local flag still reflects the user's intent.
      }
    }
    await setMessageStarred(this.db, messageId, isStarred);
  }

  async isThreadSpam(threadId: string): Promise<boolean> {
    return isThreadSpam(this.db, threadId);
  }

  /** Conversations per Gmail category (Promotions, Réseaux sociaux…) for the sub-filters. */
  async categoryCounts(
    options?: ListThreadSummariesOptions,
  ): Promise<Partial<Record<MailCategory, number>>> {
    return countByCategory(this.db, { includeArchived: false, ...options });
  }

  /** Conversation counts for the filter chips (Toutes, Non lus, Pièces jointes, Spam). */
  async conversationCounts(options?: ListThreadSummariesOptions): Promise<ConversationCounts> {
    return countThreadSummaries(this.db, { includeArchived: false, ...options });
  }

  /** Conversations of a drawer mailbox. */
  async listMailbox(id: MailboxId, limit = 200): Promise<ThreadSummary[]> {
    const { query } = mailbox(id);
    return this.listConversations({ includeArchived: false, ...query, limit });
  }

  /**
   * Total and unread conversations per drawer mailbox. Accounts whose provider
   * counts by itself (Gmail) give their exact unread numbers; the others are
   * counted from the phone.
   */
  async countMailboxes(): Promise<Record<MailboxId, MailboxCount>> {
    const accounts = await listAccounts(this.db);
    const counted = accounts.filter((account) => this.serverCounts.has(account.id));
    const local = accounts.filter((account) => !this.serverCounts.has(account.id));
    const result = {} as Record<MailboxId, MailboxCount>;
    for (const box of MAILBOXES) {
      const counts = await countThreadSummaries(this.db, { includeArchived: false, ...box.query });
      const isSpam = box.query.filter === 'spam';
      const fromServer = counted.map((account) => this.serverCounts.get(account.id)?.[box.id]);
      if (counted.length === 0 || fromServer.some((entry) => entry === undefined)) {
        // The chip counts leave the filter out: the spam box reads its own column.
        result[box.id] = isSpam
          ? { total: counts.spam, unread: counts.spam }
          : { total: counts.all, unread: counts.unread };
        continue;
      }
      let unread = fromServer.reduce((sum, entry) => sum + (entry?.unread ?? 0), 0);
      for (const account of local) {
        const own = await countThreadSummaries(this.db, {
          includeArchived: false,
          ...box.query,
          accountId: account.id,
        });
        unread += isSpam ? own.spam : own.unread;
      }
      result[box.id] = isSpam ? { total: unread, unread } : { total: counts.all, unread };
    }
    return result;
  }

  /** Exact counters from the providers that have them, at most once a minute. */
  private async refreshServerCounts(account: Account, provider: MailProvider): Promise<void> {
    if (!provider.fetchMailboxCounts) return;
    const last = this.serverCountsAt.get(account.id) ?? 0;
    if (this.now() - last < SERVER_COUNTS_TTL_MS) return;
    this.serverCountsAt.set(account.id, this.now());
    try {
      this.serverCounts.set(account.id, await provider.fetchMailboxCounts());
    } catch (error) {
      console.warn(`[MailService] counters unavailable for ${account.emailAddress}`, error);
    }
  }

  /**
   * "Signaler comme spam" / "Ce n'est pas du spam": moves the received mail of
   * the thread to the provider's spam folder (or back to the inbox), so the
   * provider's filter learns from it.
   */
  async setThreadSpam(threadId: string, isSpam: boolean): Promise<void> {
    const messages = await listMessagesByThread(this.db, threadId);
    for (const message of messages) {
      const account = await getAccount(this.db, message.accountId);
      if (!account || isSelf(message.senderAddress, account.emailAddress)) continue;
      const target = await getFolderByRole(this.db, account.id, isSpam ? 'spam' : 'inbox');
      const provider = this.registry.get(account.id);
      if (provider?.setSpam && message.remoteUid !== null) {
        try {
          await provider.setSpam(message.remoteUid, isSpam);
        } catch {
          // Applied locally anyway; the next sync reconciles.
        }
      }
      if (target) await moveMessageToFolder(this.db, message.id, target.id);
      if (isSpam && !message.isRead) await setMessageRead(this.db, message.id, true);
    }
    await recomputeThreadAggregates(this.db, threadId);
  }

  /**
   * Senders of bulk mail (newsletters, promotions), most frequent first. Older
   * messages are first checked for their List-Unsubscribe header (metadata
   * only, no content is downloaded).
   */
  async listSubscriptions(): Promise<(MailingSender & { unsubscribed: boolean })[]> {
    await this.backfillUnsubscribeHeaders();
    const done = await this.unsubscribedSenders();
    return (await listMailingSenders(this.db)).map((sender) => ({
      ...sender,
      unsubscribed: done.has(sender.address),
    }));
  }

  private async unsubscribedSenders(): Promise<Set<string>> {
    try {
      const raw = await getSetting(this.db, UNSUBSCRIBED_KEY);
      return new Set(raw ? (JSON.parse(raw) as string[]) : []);
    } catch {
      return new Set();
    }
  }

  private async rememberUnsubscribed(address: string): Promise<void> {
    const done = await this.unsubscribedSenders();
    done.add(address.toLowerCase());
    await setSetting(this.db, UNSUBSCRIBED_KEY, JSON.stringify([...done]));
  }

  private async backfillUnsubscribeHeaders(): Promise<void> {
    const missing = await listMessagesMissingUnsubscribe(this.db, 150);
    for (const message of missing) {
      const provider = this.registry.get(message.accountId);
      if (!provider?.fetchUnsubscribeHeaders) {
        await setUnsubscribeHeaders(this.db, message.id, null, null);
        continue;
      }
      try {
        const headers = await provider.fetchUnsubscribeHeaders(message.remoteUid);
        await setUnsubscribeHeaders(
          this.db,
          message.id,
          headers.listUnsubscribe,
          headers.listUnsubscribePost,
        );
      } catch {
        // Offline: retried next time the screen opens.
        return;
      }
    }
  }

  /**
   * Unsubscribe from a sender: RFC 8058 one-click POST when offered (silent,
   * no browser), else the unsubscribe email, else the web page to open.
   */
  async unsubscribe(sender: MailingSender): Promise<UnsubscribeResult> {
    const targets = parseListUnsubscribe(sender.listUnsubscribe);
    const oneClick = /list-unsubscribe=one-click/i.test(sender.listUnsubscribePost ?? '');
    if (targets.url && oneClick) {
      try {
        const response = await (this.fetchImpl ?? fetch)(targets.url, {
          method: 'POST',
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
          body: 'List-Unsubscribe=One-Click',
        });
        if (response.ok) {
          await this.rememberUnsubscribed(sender.address);
          return { kind: 'done' };
        }
      } catch {
        // Fall back to the other methods.
      }
    }
    if (targets.mailto) {
      const [address, query = ''] = targets.mailto.replace(/^mailto:/i, '').split('?');
      const params = new URLSearchParams(query);
      const result = await this.send({
        accountId: sender.accountId,
        to: decodeURIComponent(address),
        subject: params.get('subject') ?? 'unsubscribe',
        body: params.get('body') ?? 'unsubscribe',
      });
      if (result.status === 'sent') {
        await this.rememberUnsubscribed(sender.address);
        return { kind: 'done' };
      }
    }
    if (targets.url) {
      // The page finishes the job: remembered as done once opened.
      await this.rememberUnsubscribed(sender.address);
      return { kind: 'open', url: targets.url };
    }
    return { kind: 'failed' };
  }

  /** Archive every conversation whose last message comes from this sender. */
  async archiveSender(address: string): Promise<number> {
    const threads = await listThreadSummaries(this.db, { includeArchived: false });
    let count = 0;
    for (const thread of threads) {
      if (thread.contact.address.toLowerCase() === address.toLowerCase()) {
        await setThreadArchivedRow(this.db, thread.id, true);
        count += 1;
      }
    }
    return count;
  }

  /**
   * « Archiver »: the conversation leaves the list. On Gmail it also leaves
   * the inbox (label INBOX removed), exactly like archiving in Gmail. IMAP
   * archiving stays in the app: moving the mail to another server folder would
   * make the next sync drop it from the phone.
   */
  async archiveThread(threadId: string): Promise<void> {
    await this.setThreadInInbox(threadId, false);
    await setThreadArchivedRow(this.db, threadId, true);
  }

  async unarchiveThread(threadId: string): Promise<void> {
    await this.setThreadInInbox(threadId, true);
    await setThreadArchivedRow(this.db, threadId, false);
  }

  private async setThreadInInbox(threadId: string, inInbox: boolean): Promise<void> {
    const messages = await listMessagesByThread(this.db, threadId);
    for (const message of messages) {
      const provider = this.registry.get(message.accountId);
      if (!provider || provider.id !== 'gmail' || message.remoteUid === null) continue;
      const folder = await getFolderByRole(this.db, message.accountId, 'inbox');
      if (!folder || message.folderId !== folder.id) continue;
      try {
        if (inInbox) await provider.unarchive?.(message.remoteUid);
        else await provider.archive(message.remoteUid);
      } catch (error) {
        // Best effort: the conversation is archived in the app anyway.
        console.warn('[MailService] Gmail archive failed', error);
      }
    }
    if (messages[0]) this.serverCountsAt.delete(messages[0].accountId);
  }

  /** Remove every message of a thread locally and on the server. */
  async deleteThread(threadId: string): Promise<void> {
    const messages = await listMessagesByThread(this.db, threadId);
    for (const message of messages) {
      await this.deleteMessageById(message.id);
    }
    // The emptied conversation goes away (it used to linger under « Archivés »).
    const thread = await getThread(this.db, threadId);
    if (thread) await deleteEmptyThreads(this.db, thread.accountId);
  }

  async deleteMessageById(messageId: string): Promise<void> {
    const message = await getMessage(this.db, messageId);
    if (!message) {
      return;
    }
    const provider = this.registry.get(message.accountId);
    if (provider && message.remoteUid !== null) {
      try {
        await provider.moveToTrash(message.remoteUid);
      } catch {
        // Best-effort.
      }
    }
    await deleteMessage(this.db, messageId);
    await recomputeThreadAggregates(this.db, message.threadId);
  }

  async search(query: string): Promise<Message[]> {
    const trimmed = query.trim();
    if (trimmed.length === 0) {
      return [];
    }
    return searchMessages(this.db, trimmed);
  }

  /** Attachments whose file name contains the query, newest first. */
  async searchFiles(query: string): Promise<FileSearchHit[]> {
    const trimmed = query.trim();
    if (trimmed.length === 0) {
      return [];
    }
    return searchAttachmentsByName(this.db, trimmed);
  }

  /**
   * Save the compose form as a draft, locally first (never lost), then on the
   * server when the provider supports drafts. Returns the local draft id.
   */
  async saveDraft(input: SaveDraftInput): Promise<string> {
    const existing = input.draftId ? await getDraft(this.db, input.draftId) : null;
    const draft: Draft = {
      id: existing?.id ?? createId('drf'),
      accountId: input.accountId,
      remoteDraftId: existing?.remoteDraftId ?? null,
      to: parseAddressList(input.to),
      cc: input.cc ? parseAddressList(input.cc) : [],
      bcc: [],
      subject: input.subject,
      body: input.body,
      updatedAt: this.now(),
      syncState: 'pending',
    };
    await upsertDraft(this.db, draft);

    const provider = this.registry.get(input.accountId);
    if (provider?.saveDraft) {
      try {
        const remoteDraftId = await provider.saveDraft(draft.remoteDraftId, {
          to: draft.to,
          cc: draft.cc,
          bcc: [],
          subject: draft.subject,
          bodyText: draft.body,
        });
        await upsertDraft(this.db, { ...draft, remoteDraftId, syncState: 'synced' });
      } catch {
        // Offline: the local copy stays "pending" and is pushed on the next save.
      }
    }
    return draft.id;
  }

  async listDrafts(accountId: string): Promise<Draft[]> {
    return listDraftsRows(this.db, accountId);
  }

  async getDraft(draftId: string): Promise<Draft | null> {
    return getDraft(this.db, draftId);
  }

  /** Remove a draft locally and on the server (after sending or discarding it). */
  async discardDraft(draftId: string): Promise<void> {
    const draft = await getDraft(this.db, draftId);
    if (!draft) return;
    await deleteDraftRow(this.db, draftId);
    const provider = this.registry.get(draft.accountId);
    if (draft.remoteDraftId && provider?.deleteDraft) {
      try {
        await provider.deleteDraft(draft.remoteDraftId);
      } catch {
        // Already gone on the server.
      }
    }
  }

  /**
   * Send a message. For a reply, recipients and reference headers are derived
   * from the answered message ({@link buildReplyHeaders}); otherwise the raw
   * fields are used. Sent messages are persisted into the local "sent" folder.
   */
  async send(input: SendMessageInput): Promise<SendResult> {
    const account = await getAccount(this.db, input.accountId);
    if (!account) {
      return { status: 'failed', error: 'Compte introuvable' };
    }
    const provider = this.registry.get(account.id);
    if (!provider) {
      return { status: 'failed', error: 'Compte non connecté' };
    }

    let to = parseAddressList(input.to);
    let cc = input.cc ? parseAddressList(input.cc) : [];
    let subject = input.subject.trim();
    let inReplyTo: string | null = null;
    let references: string | null = null;

    const mode = input.mode ?? 'reply';
    if (input.replyToMessageId) {
      const parent = await getMessage(this.db, input.replyToMessageId);
      if (parent) {
        const headers = buildReplyHeaders(parent, account.emailAddress, mode);
        if (mode !== 'forward') {
          to = headers.to;
          cc = headers.cc;
        }
        if (subject.length === 0) {
          subject = headers.subject;
        }
        inReplyTo = headers.inReplyTo;
        references = headers.references;
      }
    }

    const picked = input.attachments ?? [];
    let files: OutgoingMessage['attachments'];
    try {
      files = await Promise.all(
        picked.map(async (file) => ({
          filename: file.filename,
          mimeType: file.mimeType,
          base64: await this.attachmentReader(file.uri),
        })),
      );
    } catch (cause) {
      return {
        status: 'failed',
        error: `Pièce jointe illisible : ${cause instanceof Error ? cause.message : String(cause)}`,
      };
    }

    const outgoing: OutgoingMessage = {
      to,
      cc,
      bcc: [],
      subject,
      bodyText: input.body,
      inReplyTo,
      references,
      attachments: files,
      messageId: formatMessageId(`${createId('m')}@${account.emailAddress}`),
      date: this.now(),
    };

    const result = await provider.send(outgoing);
    if (result.status === 'sent') {
      await this.persistSent(account, outgoing, this.now(), picked);
    }
    return result;
  }

  private async persistSent(
    account: Account,
    outgoing: OutgoingMessage,
    now: number,
    picked: PickedAttachment[] = [],
  ): Promise<void> {
    const sentFolder = await getFolderByRole(this.db, account.id, 'sent');
    if (!sentFolder) {
      return;
    }

    const messageIdHeader =
      outgoing.messageId ?? formatMessageId(`${createId('m')}@${account.emailAddress}`);
    const known = await this.buildKnownThreadMap(account.id);
    const threadKey = computeThreadKey(
      {
        messageIdHeader,
        inReplyTo: outgoing.inReplyTo ?? null,
        referencesHeader: outgoing.references ?? null,
        subject: outgoing.subject,
      },
      known,
    );
    const threadId = scopedThreadId(account.id, threadKey);

    if (!(await getThread(this.db, threadId))) {
      await upsertThread(this.db, {
        id: threadId,
        accountId: account.id,
        normalizedSubject: normalizeSubject(outgoing.subject),
        lastMessageAt: now,
        unreadCount: 0,
        isPinned: false,
        isArchived: false,
      });
    }

    // Same id the sync gives the server copy, so it updates this row in place.
    const sentId = localMessageId(
      account.id,
      parseMessageIds(messageIdHeader)[0] ?? messageIdHeader,
    );
    await upsertMessage(this.db, {
      id: sentId,
      accountId: account.id,
      folderId: sentFolder.id,
      remoteUid: null,
      messageIdHeader,
      inReplyTo: outgoing.inReplyTo ?? null,
      referencesHeader: outgoing.references ?? null,
      threadId,
      senderName: account.displayName,
      senderAddress: account.emailAddress,
      to: outgoing.to,
      cc: outgoing.cc,
      subject: outgoing.subject,
      bodyText: outgoing.bodyText,
      bodyHtmlSanitized: null,
      receivedAt: now,
      isRead: true,
      isStarred: false,
      hasAttachments: picked.length > 0,
      syncState: 'synced',
    });
    if (picked.length > 0) {
      // The local files stay viewable in the conversation right away.
      await replaceMessageAttachments(
        this.db,
        sentId,
        toLocalAttachments(
          sentId,
          picked.map((file) => ({
            filename: file.filename,
            mimeType: file.mimeType,
            sizeBytes: file.sizeBytes,
            remotePartId: null,
            contentUri: file.uri,
          })),
        ),
      );
    }
    await recomputeThreadAggregates(this.db, threadId);
  }

  private async buildKnownThreadMap(accountId: string): Promise<Map<string, string>> {
    const raw = await getThreadIdByMessageIdHeader(this.db, accountId);
    const known = new Map<string, string>();
    for (const [header, threadId] of raw) {
      for (const id of parseMessageIds(header)) {
        known.set(id, threadKeyOf(threadId));
      }
    }
    return known;
  }

  async listRules(): Promise<NotificationRule[]> {
    return listRulesRepo(this.db);
  }

  async saveRule(rule: NotificationRule): Promise<void> {
    await upsertRule(this.db, rule);
  }

  async setRuleEnabled(ruleId: string, enabled: boolean): Promise<void> {
    await setRuleEnabledRow(this.db, ruleId, enabled);
  }

  async deleteRule(ruleId: string): Promise<void> {
    await deleteRuleRow(this.db, ruleId);
  }

  /** Resolve and present notifications for messages that just arrived. */
  async notifyIncoming(account: Account, messages: Message[]): Promise<void> {
    if (!this.notifier || messages.length === 0) {
      return;
    }
    const watched = this.settings.realtimeMode === 'idle' && isRealtimeCapable(account);
    if (watched && this.foregroundSince === null) {
      return;
    }
    const rules = await listRulesRepo(this.db, account.id);
    const spamFolder = await getFolderByRole(this.db, account.id, 'spam');
    for (const message of messages) {
      // Arrived while the app was in the background: already rung by the service.
      if (watched && this.foregroundSince !== null && message.receivedAt < this.foregroundSince) {
        continue;
      }
      // Spam is visible in the list (flagged) but never rings.
      if (
        message.isRead ||
        isSelf(message.senderAddress, account.emailAddress) ||
        (spamFolder && message.folderId === spamFolder.id)
      ) {
        continue;
      }
      const decision = resolveNotification({
        message,
        rules,
        defaults: {
          soundId: this.settings.defaultSoundId,
          vibrationMode: 'default',
        },
        quietHours: this.settings.quietHours,
        now: new Date(this.now()),
        contentMode: this.settings.contentMode,
      });
      await this.notifier.present(
        decision,
        `/open-mail?thread=${encodeURIComponent(message.threadId)}`,
        message.threadId,
      );
    }
  }

  async presentTestNotification(soundId: string | null): Promise<void> {
    await this.notifier?.presentTest(soundId);
  }

  /** Create the notification channels without asking for the permission. */
  async configureNotificationChannels(): Promise<void> {
    await this.notifier?.configure();
  }

  async ensureNotificationsConfigured(): Promise<boolean> {
    if (!this.notifier) {
      return false;
    }
    await this.notifier.configure();
    return this.notifier.requestPermission();
  }

  /** Wipe all local data for an account (settings screen), including its tokens. */
  /** The OAuth scopes granted to an account, as stored with its tokens. */
  async getAccountScope(accountId: string): Promise<string | null> {
    const tokens = await this.tokenStore?.load(accountId);
    return tokens?.scope ?? null;
  }

  /**
   * Revoke the account's Google authorisation (best effort: offline must not
   * block signing out), then delete it and its local mail.
   */
  /**
   * Sign an account out. Local data goes first and fast, so the screen never
   * waits on the network: the account leaves the sync (a run in progress stops
   * at its next write), its rows are deleted, then Google is asked to revoke
   * the token in the background.
   */
  async signOutAccount(accountId: string): Promise<void> {
    const removedAccount = await getAccount(this.db, accountId);
    this.removing.add(accountId);
    this.registry.remove(accountId);
    this.serverCounts.delete(accountId);
    this.serverCountsAt.delete(accountId);
    await deleteSetting(this.db, `${SYNC_CURSOR_KEY}${accountId}`).catch(() => undefined);
    const tokens = await this.tokenStore?.load(accountId).catch(() => null);

    // Let a running sync notice the cancellation, but never wait long for it
    // (a first Gmail sync or a slow download can take minutes).
    const running = this.syncRun;
    if (running) {
      await Promise.race([running.catch(() => undefined), delay(SIGN_OUT_SYNC_WAIT_MS)]);
    }

    await this.deleteAccountData(accountId);
    await this.refreshNames();

    // A write already in flight when we deleted may have landed after it:
    // clean up again once that run is really over.
    if (running) {
      void running
        .catch(() => undefined)
        .then(() => deleteAccount(this.db, accountId))
        .finally(() => this.removing.delete(accountId));
    } else {
      this.removing.delete(accountId);
    }

    // This phone stops receiving pushes for the address (before revoking the token).
    const pushConfig = this.gmailPush;
    const fcmToken = this.fcmToken;
    const account = removedAccount;
    const unregister =
      pushConfig && fcmToken && account && tokens?.accessToken
        ? disableGmailPush(
            { email: account.emailAddress, accessToken: tokens.accessToken },
            fcmToken,
            pushConfig,
            this.fetchImpl,
          )
        : Promise.resolve();
    this.gmailWatchedAt.delete(accountId);

    const token = tokens?.refreshToken ?? tokens?.accessToken;
    if (token) void unregister.finally(() => this.revokeGoogleToken(token));
  }

  /** Best effort, at most a few seconds: offline must not block signing out. */
  private async revokeGoogleToken(token: string): Promise<void> {
    const controller = typeof AbortController === 'undefined' ? null : new AbortController();
    const timer = setTimeout(() => controller?.abort(), REVOKE_TIMEOUT_MS);
    try {
      await (this.fetchImpl ?? fetch)(
        `https://oauth2.googleapis.com/revoke?token=${encodeURIComponent(token)}`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
          signal: controller?.signal,
        },
      );
    } catch (cause) {
      console.warn('[MailService] token revocation failed', cause);
    } finally {
      clearTimeout(timer);
    }
  }

  async deleteAccountData(accountId: string): Promise<void> {
    this.registry.remove(accountId);
    await this.tokenStore?.remove(accountId);
    await this.imapCredentials?.remove(accountId);
    await deleteAccount(this.db, accountId);
  }
}
