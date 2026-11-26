import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';

import { MailsService } from '../../../services/mails/mails-service';
import { createMailsServiceMock, TEST_MAIL } from '../../../testing/test-doubles';
import { Mail } from '../../../types/mails';
import { MailEdit } from './mail-edit';

describe('MailEdit', () => {
  let component: MailEdit;
  let fixture: ComponentFixture<MailEdit>;
  let mailsService: ReturnType<typeof createMailsServiceMock>;

  beforeEach(async () => {
    mailsService = createMailsServiceMock();
    await TestBed.configureTestingModule({
      imports: [MailEdit],
      providers: [
        MessageService,
        { provide: MailsService, useValue: mailsService },
        { provide: Router, useValue: { navigate: vi.fn() } },
      ],
    })
      .compileComponents();

  });

  async function render() {
    fixture = TestBed.createComponent(MailEdit);
    fixture.componentRef.setInput('id', TEST_MAIL.id);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('loads an editable draft', async () => {
    const draft = { ...TEST_MAIL, status: 'DRAFT' } as Mail;
    mailsService.getMailById.mockReturnValue(of(draft));

    await render();

    expect(component).toBeTruthy();
    expect(mailsService.getMailById).toHaveBeenCalledWith(TEST_MAIL.id);
    expect(fixture.nativeElement.textContent).toContain('Edit mail');
    expect(fixture.nativeElement.querySelector('#subject').value).toBe(TEST_MAIL.subject);
  });

  it('does not render an edit form for a sent mail', async () => {
    await render();

    expect(fixture.nativeElement.querySelector('#subject')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Only draft mails can be edited.');
  });

  it('does not render a blank edit form when loading fails', async () => {
    mailsService.getMailById.mockReturnValue(
      throwError(() => ({ error: { message: 'Mail not found' } })),
    );

    await render();

    expect(fixture.nativeElement.querySelector('#subject')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Mail not found');
  });
});
