import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { vi } from 'vitest';

import { MailsService } from '../../../services/mails/mails-service';
import { createMailsServiceMock } from '../../../testing/test-doubles';
import { MailCreate } from './mail-create';

describe('MailCreate', () => {
  let component: MailCreate;
  let fixture: ComponentFixture<MailCreate>;
  let mailsService: ReturnType<typeof createMailsServiceMock>;

  beforeEach(async () => {
    mailsService = createMailsServiceMock();
    await TestBed.configureTestingModule({
      imports: [MailCreate],
      providers: [
        MessageService,
        { provide: MailsService, useValue: mailsService },
        { provide: Router, useValue: { navigate: vi.fn() } },
      ],
    })
      .compileComponents();

    fixture = TestBed.createComponent(MailCreate);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
    expect(mailsService.getAllUsers).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.textContent).toContain('Create mail');
  });
});
