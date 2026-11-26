import { of } from 'rxjs';
import { vi } from 'vitest';

import { Mail } from '../types/mails';

export const TEST_MAIL = {
  id: 'mail-id',
  sender: {
    id: 'sender-id',
    firstName: 'External',
    lastName: 'Sender',
    email: 'sender@example.test',
  },
  subject: 'Test subject',
  content: 'Test content',
  status: 'SENT',
  source: 'EXTERN',
  read: false,
  to: [],
  cc: [],
  bcc: [],
  replyTo: [],
  attachments: [],
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
  sentAt: '2026-01-01T00:00:00Z',
} as Mail;

export function createAuthServiceMock(currentUserEmail = 'agent@example.test') {
  return {
    login: vi.fn(),
    logout: vi.fn(),
    isAuthenticated: vi.fn(() => of({ isAuthenticated: true })),
    getAccessToken: vi.fn(() => 'test-access-token'),
    getUserData: vi.fn(() => of({ email: currentUserEmail })),
  };
}

export function createMailsServiceMock(mail: Mail = TEST_MAIL) {
  return {
    getIncomingMails: vi.fn(() => of<Mail[]>([])),
    getDrafts: vi.fn(() => of<Mail[]>([])),
    getSentMails: vi.fn(() => of<Mail[]>([])),
    getMailById: vi.fn(() => of(mail)),
    getAllUsers: vi.fn(() => of([])),
    getExternalContacts: vi.fn(() => of([])),
    fetchAttachment: vi.fn(() => of(new Blob())),
    downloadAttachment: vi.fn(() => of(new Blob())),
    sendMail: vi.fn(() => of(undefined)),
    deleteMail: vi.fn(() => of(undefined)),
    createDraft: vi.fn(() => of(mail)),
    createAndSendMail: vi.fn(() => of(mail)),
    updateMail: vi.fn(() => of(mail)),
  };
}
