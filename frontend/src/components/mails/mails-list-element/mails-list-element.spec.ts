import { Component, Input } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { TagModule } from 'primeng/tag';

import { MailsListElement } from './mails-list-element';
import { Mail } from '../../../types/mails';

@Component({
  selector: 'p-tag',
  standalone: true,
  template: '',
})
class TagStub {
  @Input() value: string | undefined;
  @Input() severity: string | undefined;
}

describe('MailsListElement', () => {
  let component: MailsListElement;
  let fixture: ComponentFixture<MailsListElement>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [MailsListElement],
      providers: [
        {
          provide: Router,
          useValue: { navigate: () => Promise.resolve(true) },
        },
      ],
    })
      .overrideComponent(MailsListElement, {
        remove: { imports: [TagModule] },
        add: { imports: [TagStub] },
      })
      .compileComponents();

    fixture = TestBed.createComponent(MailsListElement);
    fixture.componentRef.setInput('mail', {
      id: 'mail-id',
      sender: { id: 'sender-id', firstName: 'Test', lastName: 'Sender', email: 'sender@example.test' },
      subject: 'Test subject',
      content: 'Test content',
      status: 'SENT',
      source: 'INTERN',
      read: false,
      to: [],
      cc: [],
      bcc: [],
      replyTo: [],
      attachments: [],
      createdAt: '2026-01-01T00:00:00',
      updatedAt: '2026-01-01T00:00:00',
    } as Mail);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('shows the unread indicator for unread mail', () => {
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.unread-dot')).not.toBeNull();
  });

  it('hides the unread indicator for read mail', () => {
    fixture.componentRef.setInput('mail', { ...component.mail, read: true });
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.unread-dot')).toBeNull();
  });
});
