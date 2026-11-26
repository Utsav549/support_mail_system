import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';

import { MailsService } from '../../../services/mails/mails-service';
import { createMailsServiceMock } from '../../../testing/test-doubles';
import { MailDrafts } from './mail-drafts';

describe('MailDrafts', () => {
  let component: MailDrafts;
  let fixture: ComponentFixture<MailDrafts>;
  let mailsService: ReturnType<typeof createMailsServiceMock>;

  beforeEach(async () => {
    mailsService = createMailsServiceMock();
    await TestBed.configureTestingModule({
      imports: [MailDrafts],
      providers: [MessageService, { provide: MailsService, useValue: mailsService }],
    })
      .compileComponents();

    fixture = TestBed.createComponent(MailDrafts);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
    expect(mailsService.getDrafts).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.textContent).toContain('Drafts');
  });
});
