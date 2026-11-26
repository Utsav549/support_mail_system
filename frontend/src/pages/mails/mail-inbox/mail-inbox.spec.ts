import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';

import { MailsService } from '../../../services/mails/mails-service';
import { createMailsServiceMock, TEST_MAIL } from '../../../testing/test-doubles';
import { MailInbox } from './mail-inbox';

describe('MailInbox', () => {
  let component: MailInbox;
  let fixture: ComponentFixture<MailInbox>;
  let mailsService: ReturnType<typeof createMailsServiceMock>;

  beforeEach(async () => {
    mailsService = createMailsServiceMock();
    mailsService.getIncomingMails.mockReturnValue(of([TEST_MAIL]));
    await TestBed.configureTestingModule({
      imports: [MailInbox],
      providers: [MessageService, { provide: MailsService, useValue: mailsService }],
    })
      .compileComponents();

    fixture = TestBed.createComponent(MailInbox);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
    expect(mailsService.getIncomingMails).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.textContent).toContain('Inbox');
  });

  it('renders an incoming SENT mail as RECEIVED', () => {
    expect(TEST_MAIL.status).toBe('SENT');
    expect(fixture.nativeElement.textContent).toContain('RECEIVED');
    expect(fixture.nativeElement.textContent).not.toContain('SENT');
  });
});
