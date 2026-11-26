import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of, Subject } from 'rxjs';

import { AuthService } from '../../../services/auth/auth-service';
import { MailsService } from '../../../services/mails/mails-service';
import {
  createAuthServiceMock,
  createMailsServiceMock,
  TEST_MAIL,
} from '../../../testing/test-doubles';
import { Mail } from '../../../types/mails';
import { MailDetails } from './mail-details';

describe('MailDetails', () => {
  let component: MailDetails;
  let fixture: ComponentFixture<MailDetails>;
  let mailsService: ReturnType<typeof createMailsServiceMock>;

  beforeEach(async () => {
    mailsService = createMailsServiceMock();
    await TestBed.configureTestingModule({
      imports: [MailDetails],
      providers: [
        provideRouter([]),
        MessageService,
        { provide: AuthService, useValue: createAuthServiceMock() },
        { provide: MailsService, useValue: mailsService },
      ],
    })
      .compileComponents();

  });

  async function render(mail: Mail = TEST_MAIL) {
    mailsService.getMailById.mockReturnValue(of(mail));
    fixture = TestBed.createComponent(MailDetails);
    fixture.componentRef.setInput('id', mail.id);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('should create', async () => {
    await render();

    expect(component).toBeTruthy();
    expect(mailsService.getMailById).toHaveBeenCalledWith(TEST_MAIL.id);
    expect(fixture.nativeElement.querySelector('h1')?.textContent).toContain(TEST_MAIL.subject);
  });

  it('does not offer sending an already sent mail', async () => {
    await render({
      ...TEST_MAIL,
      sender: { ...TEST_MAIL.sender, email: 'agent@example.test' },
    });

    expect(fixture.nativeElement.querySelector('.pi-envelope')).toBeNull();
    expect(fixture.nativeElement.querySelector('button .pi-pencil')).toBeNull();
  });

  it('prevents duplicate draft sends while a send is pending', async () => {
    const pendingSend = new Subject<undefined>();
    mailsService.sendMail.mockReturnValue(pendingSend);
    await render({
      ...TEST_MAIL,
      sender: { ...TEST_MAIL.sender, email: 'agent@example.test' },
      status: 'DRAFT',
    } as Mail);

    const sendButton = fixture.nativeElement.querySelector('.pi-envelope').closest('button');
    sendButton.click();
    sendButton.click();

    expect(mailsService.sendMail).toHaveBeenCalledOnce();
  });

  it('does not request an image preview for a non-image attachment', async () => {
    await render({
      ...TEST_MAIL,
      attachments: [
        {
          size: 4,
          fileName: 'notes.txt',
          mimeType: 'text/plain',
          path: 'attachment-path',
          url: '',
          blob: new Blob(['test']),
        },
      ],
    });

    expect(mailsService.fetchAttachment).not.toHaveBeenCalled();
    expect(fixture.nativeElement.querySelector('p-image')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('notes.txt');
  });
});
