import { describePermissions } from './permissions';

describe('describePermissions', () => {
  it('labels granted scopes and flags missing contact access', () => {
    expect(
      describePermissions(
        'https://mail.google.com/ https://www.googleapis.com/auth/userinfo.email openid',
      ),
    ).toEqual([
      { label: 'Mails : lecture et envoi', granted: true },
      { label: 'Adresse e-mail', granted: true },
      { label: 'Contacts', granted: false },
    ]);
  });

  it('labels the narrower gmail.modify access', () => {
    expect(
      describePermissions(
        'https://www.googleapis.com/auth/gmail.modify https://www.googleapis.com/auth/contacts.readonly',
      ),
    ).toEqual([
      { label: 'Mails : lecture et envoi', granted: true },
      { label: 'Contacts', granted: true },
    ]);
  });

  it('marks contact access as granted when present', () => {
    expect(describePermissions('https://www.googleapis.com/auth/contacts.readonly')).toEqual([
      { label: 'Contacts', granted: true },
    ]);
  });

  it('handles an unknown scope string', () => {
    expect(describePermissions(null)).toEqual([{ label: 'Contacts', granted: false }]);
  });
});
