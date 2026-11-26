import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';

import { MailsService } from '../../../services/mails/mails-service';
import { createMailsServiceMock } from '../../../testing/test-doubles';
import { MailSent } from './mail-sent';

describe('MailSent', () => {
  let component: MailSent;
  let fixture: ComponentFixture<MailSent>;
  let mailsService: ReturnType<typeof createMailsServiceMock>;

  beforeEach(async () => {
    mailsService = createMailsServiceMock();
    await TestBed.configureTestingModule({
      imports: [MailSent],
      providers: [MessageService, { provide: MailsService, useValue: mailsService }],
    })
      .compileComponents();

    fixture = TestBed.createComponent(MailSent);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
    expect(mailsService.getSentMails).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.textContent).toContain('Sent');
  });
});
