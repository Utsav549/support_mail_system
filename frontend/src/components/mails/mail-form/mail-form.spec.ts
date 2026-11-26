import { ChangeDetectorRef } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { By } from '@angular/platform-browser';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { FileSelectEvent, FileUpload } from 'primeng/fileupload';
import { throwError } from 'rxjs';
import { vi } from 'vitest';

import { MailsService } from '../../../services/mails/mails-service';
import { createMailsServiceMock } from '../../../testing/test-doubles';
import { MailForm } from './mail-form';

describe('MailForm', () => {
  let component: MailForm;
  let fixture: ComponentFixture<MailForm>;
  let mailsService: ReturnType<typeof createMailsServiceMock>;

  beforeEach(async () => {
    mailsService = createMailsServiceMock();
    await TestBed.configureTestingModule({
      imports: [MailForm],
      providers: [
        MessageService,
        { provide: MailsService, useValue: mailsService },
        { provide: Router, useValue: { navigate: vi.fn() } },
      ],
    })
      .compileComponents();

    fixture = TestBed.createComponent(MailForm);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
    expect(mailsService.getAllUsers).toHaveBeenCalledOnce();
    expect(mailsService.getExternalContacts).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.querySelector('#subject')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('#content')).not.toBeNull();
  });

  it('renders selected files without Pending or non-image thumbnails', () => {
    const fileUploadElement = fixture.debugElement.query(By.directive(FileUpload));
    const fileUpload = fileUploadElement.componentInstance as FileUpload;
    const pdf = new File(['pdf'], 'document.pdf', { type: 'application/pdf' });
    const text = new File(['text'], 'notes.txt', { type: 'text/plain' });
    const image = Object.assign(new File(['image'], 'photo.png', { type: 'image/png' }), {
      objectURL: 'data:image/png;base64,iVBORw0KGgo=',
    });
    const files = [pdf, text, image];
    fileUpload.accept = undefined;
    fileUpload.files = files;
    component.onFileSelect({ files } as FileSelectEvent);
    fileUploadElement.injector.get(ChangeDetectorRef).markForCheck();

    fixture.detectChanges();

    const uploadElement = fixture.nativeElement.querySelector('p-fileupload');
    const rows = Array.from(
      uploadElement.querySelectorAll('.p-fileupload-file'),
    ) as HTMLElement[];
    const rowFor = (fileName: string) =>
      rows.find((row) => row.textContent?.includes(fileName)) as HTMLElement;

    expect(uploadElement.textContent).not.toContain('Pending');
    expect(uploadElement.querySelector('p-badge')).toBeNull();
    expect(rowFor('document.pdf').querySelector('img')).toBeNull();
    expect(rowFor('document.pdf').querySelector('.pi-file')).not.toBeNull();
    expect(rowFor('notes.txt').querySelector('img')).toBeNull();
    expect(rowFor('notes.txt').querySelector('.pi-file')).not.toBeNull();
    expect(rowFor('photo.png').querySelector('img')).not.toBeNull();
    expect(rows.every((row) => row.querySelector('.p-fileupload-file-size')?.textContent)).toBe(true);

    rowFor('document.pdf').querySelector('button')?.click();
    fixture.detectChanges();

    expect(fileUpload.files).toEqual([text, image]);
    expect(component['uploadedFiles']()).toEqual([text, image]);
  });

  it('does not show success when sending fails', () => {
    const messageService = TestBed.inject(MessageService);
    const addMessage = vi.spyOn(messageService, 'add');
    mailsService.createAndSendMail.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 400,
            error: { message: 'Mail could not be sent' },
          }),
      ),
    );
    component['mailForm'].setValue({ subject: 'Subject', content: 'Content' });
    component['selectedToUsers'].set(['recipient-id']);

    component.onSubmit();

    expect(addMessage).toHaveBeenCalledWith(
      expect.objectContaining({ severity: 'error', detail: 'Mail could not be sent' }),
    );
    expect(addMessage).not.toHaveBeenCalledWith(expect.objectContaining({ severity: 'success' }));
  });

  it('rejects the same recipient across to and cc', () => {
    const messageService = TestBed.inject(MessageService);
    const addMessage = vi.spyOn(messageService, 'add');
    component['mailForm'].setValue({ subject: 'Subject', content: 'Content' });
    component['selectedToUsers'].set(['recipient-id']);
    component['selectedCcUsers'].set(['recipient-id']);

    component.onSubmit();

    expect(mailsService.createAndSendMail).not.toHaveBeenCalled();
    expect(addMessage).toHaveBeenCalledWith(
      expect.objectContaining({
        severity: 'warn',
        detail: 'A recipient can only be selected once across To, CC and BCC',
      }),
    );
  });
});
