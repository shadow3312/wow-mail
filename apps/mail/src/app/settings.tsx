import { MaterialIcons } from '@expo/vector-icons';
import Constants from 'expo-constants';
import { router, useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import type { Account, NotificationRule } from '@wouah/core/models';
import { describePermissions, type PermissionTag } from '@wouah/core/permissions';
import type { AppSettings } from '@wouah/core/settings';
import { DEFAULT_SETTINGS } from '@wouah/core/settings';
import { gmailPushStatus, realtimeTransports } from '@/realtime/use-realtime';
import type { RealtimeStatus } from '@/realtime/transport';
import { useApp } from '@/state/app-context';
import { usePermissions } from '@/state/use-permissions';
import { useServiceQuery } from '@/state/use-service-query';
import { formatFileSize } from '@wouah/core/attachments';
import {
  AccountRow,
  AppBar,
  AppText,
  Avatar,
  Radius,
  SettingRow,
  SettingsGroup,
  Spacing,
  useAppTheme,
  showAlert,
  showChoice,
} from '@/ui';
import { showToast } from '@/ui/toast';

interface SettingsData {
  accounts: Account[];
  permissions: Record<string, PermissionTag[]>;
  rules: NotificationRule[];
  settings: AppSettings;
}

const INITIAL: SettingsData = {
  accounts: [],
  permissions: {},
  rules: [],
  settings: DEFAULT_SETTINGS,
};

const CONTENT_MODES: {
  value: AppSettings['contentMode'];
  label: string;
  description: string;
  icon: string;
}[] = [
  {
    value: 'full',
    label: 'Complet',
    description: 'Expéditeur, objet et début du message',
    icon: 'notes',
  },
  {
    value: 'sender',
    label: 'Expéditeur seul',
    description: 'Sans l’objet ni le texte',
    icon: 'person-outline',
  },
  {
    value: 'hidden',
    label: 'Masqué',
    description: '« Nouveau message » uniquement',
    icon: 'visibility-off',
  },
];

const THEMES: { value: AppSettings['theme']; label: string; description?: string; icon: string }[] =
  [
    {
      value: 'system',
      label: 'Système',
      description: 'Suit le réglage du téléphone',
      icon: 'brightness-auto',
    },
    { value: 'light', label: 'Clair', icon: 'light-mode' },
    { value: 'dark', label: 'Sombre', icon: 'dark-mode' },
  ];

const AUTO_PREVIEW: { value: string; label: string; short: string }[] = [
  { value: '0', label: 'Jamais', short: 'Jamais' },
  { value: '3', label: 'Jusqu’à 3 Mo', short: '≤ 3 Mo' },
  { value: '10', label: 'Jusqu’à 10 Mo', short: '≤ 10 Mo' },
];

const CELLULAR_CONFIRM: { value: string; label: string; short: string }[] = [
  { value: '0', label: 'Ne jamais demander', short: 'Jamais' },
  { value: '5', label: 'Au-delà de 5 Mo', short: '> 5 Mo' },
  { value: '10', label: 'Au-delà de 10 Mo', short: '> 10 Mo' },
];

function describeRealtime(enabled: boolean, status: RealtimeStatus | null): string {
  if (!enabled) {
    return 'Désactivées · les mails sont relevés environ toutes les 15 min, quand Android le permet';
  }
  if (status?.running && status.accounts.length > 0) {
    const count = status.accounts.length;
    return `Connexion permanente active · ${count} compte${count > 1 ? 's' : ''} surveillé${
      count > 1 ? 's' : ''
    } · le mail sonne dès son arrivée`;
  }
  return 'Le mail sonne dès son arrivée (connexion permanente, petite notification fixe)';
}

function labelOf<T extends string>(options: { value: T; label: string }[], value: T): string {
  return options.find((option) => option.value === value)?.label ?? value;
}

function shortOf(options: { value: string; short: string }[], value: string): string {
  return options.find((option) => option.value === value)?.short ?? value;
}

/** Choice sheet with the current value ticked. */
/** The sign-out screen never spins longer than this. */
const SIGN_OUT_TIMEOUT_MS = 8000;

function choose<T extends string>(
  title: string,
  options: { value: T; label: string; description?: string; icon?: string }[],
  current: T,
  onPick: (value: T) => void,
) {
  showChoice(title, options, current, onPick);
}

export default function SettingsScreen() {
  const colors = useAppTheme();
  const { service, biometricsAvailable, setTheme, theme, invalidate, applyRealtime } = useApp();
  const { idle: idleTransport } = realtimeTransports();
  const [gmailPush, setGmailPush] = useState<{
    addresses: string[];
    fcmToken: boolean;
    error: string | null;
  }>({ addresses: [], fcmToken: false, error: null });
  useFocusEffect(
    useCallback(() => {
      setGmailPush({ ...gmailPushStatus(), ...service.gmailPushState() });
    }, [service]),
  );
  const testInstantGmail = useCallback(() => {
    showAlert(
      'Tester Gmail instantané',
      'Le relais va envoyer un signal à ce téléphone dans 15 secondes. Fermez l’application maintenant (bouton Accueil) : une notification « Test réussi » doit apparaître.',
      [
        { text: 'Annuler', style: 'cancel' },
        {
          text: 'Lancer le test',
          onPress: () => {
            service
              .testGmailPush(15)
              .then(() => showToast('Test lancé : fermez l’app'))
              .catch((cause: unknown) =>
                showAlert(
                  'Test impossible',
                  cause instanceof Error ? cause.message : String(cause),
                  undefined,
                  { icon: 'error-outline' },
                ),
              );
          },
        },
      ],
      { icon: 'notifications-active' },
    );
  }, [service]);

  const { data, reload } = useServiceQuery<SettingsData>(async (mailService) => {
    const [accounts, rules] = await Promise.all([
      mailService.listAccounts(),
      mailService.listRules(),
    ]);
    const permissions: Record<string, PermissionTag[]> = {};
    for (const account of accounts) {
      permissions[account.id] =
        account.authType === 'oauth'
          ? describePermissions(await mailService.getAccountScope(account.id))
          : [];
    }
    return { accounts, permissions, rules, settings: mailService.getSettings() };
  }, INITIAL);

  useFocusEffect(
    useCallback(() => {
      void reload();
    }, [reload]),
  );

  const [cacheBytes, setCacheBytes] = useState(0);
  useFocusEffect(
    useCallback(() => {
      setCacheBytes(service.attachmentCacheSize());
    }, [service]),
  );

  const [realtime, setRealtime] = useState<RealtimeStatus | null>(null);
  const refreshRealtimeStatus = useCallback(() => {
    if (!idleTransport.isAvailable()) return;
    idleTransport
      .status()
      .then(setRealtime)
      .catch(() => setRealtime(null));
  }, [idleTransport]);
  useFocusEffect(refreshRealtimeStatus);

  const updateSettings = useCallback(
    (patch: Partial<AppSettings>) => {
      void (async () => {
        await service.updateSettings(patch);
        await reload();
        // Notification preferences and the mode are applied by the native service too.
        await applyRealtime();
        setTimeout(refreshRealtimeStatus, 800);
      })();
    },
    [service, reload, applyRealtime, refreshRealtimeStatus],
  );

  const [signingOut, setSigningOut] = useState<string | null>(null);
  const confirmSignOut = useCallback(
    (account: Account) => {
      showAlert(
        'Se déconnecter',
        `Déconnecter ${account.emailAddress} ? L’accès de Wouah Mail à ce compte est révoqué et ses mails sont effacés de ce téléphone (ils restent dans Gmail).`,
        [
          { text: 'Annuler', style: 'cancel' },
          {
            text: 'Se déconnecter',
            style: 'destructive',
            onPress: () => {
              void (async () => {
                setSigningOut(account.emailAddress);
                let failed = false;
                try {
                  // Never more than a few seconds: local data goes first, the
                  // network (token revocation) runs in the background.
                  await Promise.race([
                    service.signOutAccount(account.id),
                    new Promise((resolve) => setTimeout(resolve, SIGN_OUT_TIMEOUT_MS)),
                  ]);
                } catch (cause) {
                  failed = true;
                  console.warn('[settings] sign-out failed', cause);
                }
                // The real-time service stops watching the removed account (not awaited).
                void applyRealtime().catch(() => undefined);
                invalidate();
                setSigningOut(null);
                if (failed) {
                  showToast('La déconnexion a échoué, réessayez.');
                  return;
                }
                // Back to the home screen, with nothing of this account left in the stack.
                setTimeout(() => {
                  if (router.canDismiss()) router.dismissAll();
                  router.replace('/discussions');
                }, 0);
              })();
            },
          },
        ],
        { icon: 'logout' },
      );
    },
    [service, invalidate, applyRealtime],
  );

  const primary = data.accounts[0];
  const permissions = usePermissions(data.settings.realtimeMode === 'idle');

  return (
    <SafeAreaView
      edges={['top', 'bottom']}
      style={[styles.screen, { backgroundColor: colors.groupedBackground }]}
    >
      <AppBar
        title="Paramètres"
        onBack={() => router.back()}
        backgroundColor={colors.groupedBackground}
      />
      <ScrollView contentContainerStyle={styles.content}>
        {/* Profile card: the main account. */}
        <View style={styles.profileWrap}>
          <Pressable
            accessibilityRole="button"
            onPress={() => router.push('/login')}
            style={({ pressed }) => [
              styles.profile,
              {
                backgroundColor: pressed ? colors.surfaceAlt : colors.card,
                borderColor: colors.separator,
              },
            ]}
            testID="settings-profile"
          >
            <Avatar
              name={primary?.displayName || primary?.emailAddress || 'Wouah Mail'}
              size={56}
              imageUri={service.getContactPhoto(primary?.emailAddress)}
            />
            <View style={styles.profileText}>
              <AppText weight="semibold" style={styles.profileName} numberOfLines={1}>
                {primary ? primary.displayName || primary.emailAddress : 'Aucun compte'}
              </AppText>
              <AppText variant="caption" color="textSecondary" numberOfLines={1}>
                {primary
                  ? data.accounts.length > 1
                    ? `${primary.emailAddress} · +${data.accounts.length - 1} compte(s)`
                    : primary.emailAddress
                  : 'Touchez pour ajouter un compte'}
              </AppText>
            </View>
            <MaterialIcons name="chevron-right" size={22} color={colors.textMuted} />
          </Pressable>
        </View>

        <SettingsGroup title="Comptes">
          {data.accounts.map((account) => (
            <AccountRow
              key={account.id}
              emailAddress={account.emailAddress}
              subtitle={`${providerLabel(account.provider)} · ${
                account.syncStatus === 'error' ? 'erreur de synchronisation' : 'synchronisé'
              }`}
              photoUri={service.getContactPhoto(account.emailAddress)}
              permissions={data.permissions[account.id] ?? []}
              onSignOut={() => confirmSignOut(account)}
              testID={`settings-account-${account.id}`}
            />
          ))}
          <SettingRow
            icon="person-add-alt"
            tone="indigo"
            label="Ajouter un compte"
            description="Gmail, Yahoo, Orange, iCloud ou IMAP"
            onPress={() => router.push('/login')}
            testID="settings-add-account"
          />
        </SettingsGroup>

        <SettingsGroup
          title="Autorisations"
          footer={
            permissions.missingVital
              ? 'Une autorisation essentielle manque : des mails peuvent arriver en retard ou sans notification.'
              : 'Wouah Mail a tout ce qu’il faut pour vous prévenir à l’arrivée d’un mail.'
          }
        >
          {permissions.states
            .filter((state) => state.granted !== null)
            .map((state) => (
              <SettingRow
                key={state.id}
                icon={state.icon}
                tone={state.granted ? 'green' : state.vital ? 'rose' : 'gray'}
                label={state.label}
                description={state.description}
                detail={state.granted ? 'Accordée' : 'Non accordée'}
                detailTone={state.granted ? 'success' : state.vital ? 'danger' : undefined}
                onPress={state.granted ? undefined : () => void permissions.request(state.id)}
                testID={`settings-permission-${state.id}`}
              />
            ))}
        </SettingsGroup>

        <SettingsGroup title="Affichage">
          <SettingRow
            icon="contrast"
            tone="violet"
            label="Thème"
            detail={labelOf(THEMES, theme)}
            onPress={() => choose('Thème', THEMES, theme, (value) => void setTheme(value))}
            testID="settings-theme"
          />
          <SettingRow
            icon="inventory-2"
            tone="gray"
            label="Discussions archivées"
            onPress={() => router.push('/archived')}
          />
          <SettingRow
            icon="delete-outline"
            tone="rose"
            label="Corbeille"
            description="Restaurer un mail supprimé"
            onPress={() => router.push('/trash')}
          />
        </SettingsGroup>

        <SettingsGroup
          title="Notifications"
          footer={describeRealtime(data.settings.realtimeMode === 'idle', realtime)}
        >
          <SettingRow
            icon="bolt"
            tone="orange"
            label="Notifications instantanées"
            value={data.settings.realtimeMode === 'idle'}
            onValueChange={(enabled) => updateSettings({ realtimeMode: enabled ? 'idle' : 'off' })}
            testID="settings-realtime"
          />
          <SettingRow
            icon="notifications-none"
            tone="indigo"
            label="Contenu affiché"
            detail={labelOf(CONTENT_MODES, data.settings.contentMode)}
            onPress={() =>
              choose(
                'Contenu des notifications',
                CONTENT_MODES,
                data.settings.contentMode,
                (contentMode) => updateSettings({ contentMode }),
              )
            }
            testID="settings-content-mode"
          />
          <SettingRow
            icon="volume-up"
            tone="blue"
            label="Tester la notification"
            onPress={() => void service.presentTestNotification('default')}
          />
          <SettingRow
            icon="tune"
            tone="gray"
            label="Réception en arrière-plan"
            onPress={() => router.push('/onboarding')}
          />
          <SettingRow
            icon="cloud-sync"
            tone="blue"
            label="Gmail instantané"
            description={
              gmailPush.error
                ? `Problème : ${gmailPush.error}`
                : gmailPush.addresses.length > 0
                  ? `Actif · ${gmailPush.addresses.join(', ')} · touchez pour tester`
                  : gmailPush.fcmToken
                    ? 'En cours d’activation…'
                    : 'Push Gmail via le serveur relais, sans connexion permanente'
            }
            detail={
              gmailPush.error ? 'Erreur' : gmailPush.addresses.length > 0 ? 'Actif' : 'En attente'
            }
            detailTone={
              gmailPush.error ? 'danger' : gmailPush.addresses.length > 0 ? 'success' : undefined
            }
            onPress={testInstantGmail}
            testID="settings-relay"
          />
        </SettingsGroup>

        <SettingsGroup title="Sonneries par expéditeur">
          {data.rules.map((rule) => (
            <SettingRow
              key={rule.id}
              icon={rule.action === 'notify' ? 'music-note' : 'notifications-off'}
              tone={rule.action === 'notify' ? 'green' : 'gray'}
              label={describeRule(rule)}
              description={rule.action === 'notify' ? 'Sonnerie dédiée' : 'Silencieux'}
              value={rule.enabled}
              onValueChange={(enabled) =>
                void (async () => {
                  await service.setRuleEnabled(rule.id, enabled);
                  await reload();
                })()
              }
              onPress={() => router.push(`/rules/edit?id=${rule.id}`)}
            />
          ))}
          <SettingRow
            icon="add"
            tone="green"
            label="Nouvelle règle"
            description="Une sonnerie pour un expéditeur ou un domaine"
            onPress={() => router.push('/rules/edit')}
            testID="settings-new-rule"
          />
        </SettingsGroup>

        <SettingsGroup
          title="Newsletters et spam"
          footer="Les mails classés spam par votre messagerie portent un badge et se retrouvent sous le filtre « Spam »."
        >
          <SettingRow
            icon="unsubscribe"
            tone="olive"
            label="Abonnements"
            description="Se désabonner en un appui"
            onPress={() => router.push('/subscriptions')}
            testID="settings-subscriptions"
          />
        </SettingsGroup>

        <SettingsGroup title="Pièces jointes et stockage">
          <SettingRow
            icon="image"
            tone="blue"
            label="Aperçu des images"
            detail={shortOf(AUTO_PREVIEW, String(data.settings.autoPreviewMaxMb))}
            onPress={() =>
              choose(
                'Aperçu automatique des images',
                AUTO_PREVIEW,
                String(data.settings.autoPreviewMaxMb),
                (value) => updateSettings({ autoPreviewMaxMb: Number(value) }),
              )
            }
            testID="settings-auto-preview"
          />
          <SettingRow
            icon="signal-cellular-alt"
            tone="green"
            label="Alerte données mobiles"
            detail={shortOf(CELLULAR_CONFIRM, String(data.settings.cellularConfirmMb))}
            onPress={() =>
              choose(
                'Confirmer en données mobiles',
                CELLULAR_CONFIRM,
                String(data.settings.cellularConfirmMb),
                (value) => updateSettings({ cellularConfirmMb: Number(value) }),
              )
            }
            testID="settings-cellular"
          />
          <SettingRow
            icon="offline-pin"
            tone="indigo"
            label="Favoris hors ligne"
            description="Télécharge les pièces jointes des mails étoilés"
            value={data.settings.offlineStarredAttachments}
            onValueChange={(enabled) => {
              updateSettings({ offlineStarredAttachments: enabled });
              if (enabled) void service.downloadStarredAttachments();
            }}
            testID="settings-offline"
          />
          <SettingRow
            icon="cleaning-services"
            tone="orange"
            label="Vider le cache"
            detail={formatFileSize(cacheBytes)}
            onPress={() =>
              showAlert('Vider le cache ?', 'Les fichiers seront retéléchargés si besoin.', [
                { text: 'Annuler', style: 'cancel' },
                {
                  text: 'Vider',
                  style: 'destructive',
                  onPress: () => void service.clearAttachmentCache().then(() => setCacheBytes(0)),
                },
              ])
            }
            testID="settings-clear-cache"
          />
        </SettingsGroup>

        <SettingsGroup title="Confidentialité et sécurité">
          <SettingRow
            icon="hide-image"
            tone="violet"
            label="Bloquer les images distantes"
            description="Évite les pixels espions"
            value={data.settings.blockRemoteImages}
            onValueChange={(enabled) => updateSettings({ blockRemoteImages: enabled })}
            testID="settings-block-images"
          />
          <SettingRow
            icon="fingerprint"
            tone="rose"
            label="Verrouillage biométrique"
            description={
              biometricsAvailable
                ? 'Empreinte ou visage à l’ouverture'
                : 'Aucune biométrie configurée sur cet appareil'
            }
            value={data.settings.biometricLock}
            onValueChange={
              biometricsAvailable
                ? (enabled) => updateSettings({ biometricLock: enabled })
                : undefined
            }
          />
        </SettingsGroup>

        <View style={styles.about}>
          <AppText weight="semibold" color="textSecondary">
            Wouah Mail
          </AppText>
          <AppText variant="caption" color="textMuted" style={styles.aboutText}>
            Version {Constants.expoConfig?.version ?? '1.0.0'} · Vos mails restent chez votre
            fournisseur, sans serveur intermédiaire.
          </AppText>
        </View>
      </ScrollView>
      {signingOut !== null ? (
        // A plain overlay, not a Modal: navigating away while an Android Modal
        // is open can crash the app.
        <View
          style={[styles.overlay, { backgroundColor: colors.scrim }]}
          pointerEvents="auto"
          testID="settings-signing-out"
        >
          <View style={[styles.overlayCard, { backgroundColor: colors.surface }]}>
            <ActivityIndicator color={colors.primary} />
            <AppText weight="semibold">Déconnexion…</AppText>
            <AppText variant="caption" color="textSecondary" numberOfLines={1}>
              {signingOut}
            </AppText>
          </View>
        </View>
      ) : null}
    </SafeAreaView>
  );
}

function providerLabel(provider: string): string {
  if (provider === 'gmail') return 'Gmail';
  if (provider === 'imap') return 'IMAP';
  return provider.charAt(0).toUpperCase() + provider.slice(1);
}

function describeRule(rule: NotificationRule): string {
  const target = rule.matchValue.length > 0 ? rule.matchValue : 'Tous les expéditeurs';
  switch (rule.matchType) {
    case 'sender':
      return `Expéditeur : ${target}`;
    case 'domain':
      return `Domaine : ${target}`;
    case 'subject':
      return `Objet contient : ${target}`;
    case 'vip':
      return `VIP : ${target}`;
    default:
      return target;
  }
}

const styles = StyleSheet.create({
  screen: {
    flex: 1,
  },
  content: {
    paddingBottom: Spacing.xxl,
  },
  profileWrap: {
    paddingHorizontal: Spacing.lg,
    paddingTop: Spacing.sm,
  },
  profile: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: Spacing.md + 2,
    padding: Spacing.lg,
    borderRadius: Radius.lg,
    borderWidth: StyleSheet.hairlineWidth,
  },
  profileText: {
    flex: 1,
    gap: 2,
  },
  profileName: {
    fontSize: 18,
    lineHeight: 24,
  },
  overlay: {
    ...StyleSheet.absoluteFill,
    alignItems: 'center',
    justifyContent: 'center',
  },
  overlayCard: {
    alignItems: 'center',
    gap: Spacing.sm,
    paddingHorizontal: Spacing.xl,
    paddingVertical: Spacing.lg,
    borderRadius: Radius.lg,
    minWidth: 220,
  },
  about: {
    alignItems: 'center',
    gap: 2,
    paddingHorizontal: Spacing.xxl,
    paddingTop: Spacing.xxl,
  },
  aboutText: {
    textAlign: 'center',
    lineHeight: 18,
  },
});
