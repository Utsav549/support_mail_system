export type ExternalContact = {
  id: string | null;
  recipientId: string;
  email: string;
  displayName: string | null;
  firstSeenAt: string;
  lastSeenAt: string;
};
