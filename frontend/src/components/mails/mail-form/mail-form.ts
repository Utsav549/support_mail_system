import { Component, inject, signal, OnInit, Input, OnChanges, SimpleChanges } from '@angular/core';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
  FormsModule,
} from '@angular/forms';
import { MailsService } from '../../../services/mails/mails-service';
import { MessageService } from 'primeng/api';
import { ChipModule } from 'primeng/chip';
import { ButtonModule } from 'primeng/button';
import { Router } from '@angular/router';
import { Toast } from 'primeng/toast';
import { CommonModule } from '@angular/common';
import { MultiSelectModule } from 'primeng/multiselect';
import { TextareaModule } from 'primeng/textarea';
import { FileRemoveEvent, FileSelectEvent, FileUploadModule } from 'primeng/fileupload';
import { User } from '../../../types/user';
import { CreateMail, Mail } from '../../../types/mails';
import { InputTextModule } from 'primeng/inputtext';
import { ImageModule } from 'primeng/image';
import { Attachment, isImageAttachment } from '../../../types/attachment';
import { HttpErrorResponse } from '@angular/common/http';
import { ExternalContact } from '../../../types/external-contact';
import { catchError, forkJoin, of } from 'rxjs';

@Component({
  selector: 'app-mail-form',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    FormsModule,
    ChipModule,
    ButtonModule,
    MultiSelectModule,
    TextareaModule,
    FileUploadModule,
    Toast,
    InputTextModule,
    ImageModule,
  ],
  templateUrl: './mail-form.html',
})
export class MailForm implements OnInit, OnChanges {
  @Input() mailData: Mail | null = null;
  @Input() replyToMailId: string | null = null;
  @Input() title: string = 'Create Mail';

  private mailsService = inject(MailsService);
  private messageService = inject(MessageService);
  private router = inject(Router);

  protected mailForm = new FormGroup({
    subject: new FormControl('', [Validators.required, Validators.maxLength(1000)]),
    content: new FormControl('', [Validators.required, Validators.maxLength(500)]),
  });

  protected internalUsers = signal<User[]>([]);
  protected externalContacts = signal<ExternalContact[]>([]);
  protected selectedToUsers = signal<string[]>([]);
  protected selectedCcUsers = signal<string[]>([]);
  protected selectedBccUsers = signal<string[]>([]);
  protected selectedReplyToUsers = signal<string[]>([]);
  protected selectedExternalToUsers = signal<string[]>([]);
  protected selectedExternalCcUsers = signal<string[]>([]);
  protected selectedExternalBccUsers = signal<string[]>([]);
  protected selectedExternalReplyToUsers = signal<string[]>([]);
  protected uploadedFiles = signal<File[]>([]);
  protected isLoading = signal(false);
  protected attachments = signal<Attachment[]>([]);
  private replyToMail = signal<Mail | null>(null);
  private recipientOptionsLoaded = false;

  ngOnInit() {
    this.loadRecipientOptions();
    this.loadReplyToMail();
  }

  ngOnChanges(changes: SimpleChanges) {
    this.fillForm();

    if (changes['replyToMailId'] && !changes['replyToMailId'].firstChange) {
      this.loadReplyToMail();
    }
  }

  private loadReplyToMail() {
    if (!this.replyToMailId) {
      this.replyToMail.set(null);
      return;
    }

    this.mailsService.getMailById(this.replyToMailId).subscribe({
      next: (mail) => {
        this.replyToMail.set(mail);
        this.fillForm();
      },
      error: (error) => this.handleMailError(error, 'Failed to load mail to reply to'),
    });
  }

  private loadRecipientOptions() {
    forkJoin({
      internalUsers: this.mailsService.getAllUsers().pipe(
        catchError(() => {
          this.showRecipientLoadError('internal users');
          return of<User[]>([]);
        }),
      ),
      externalContacts: this.mailsService.getExternalContacts().pipe(
        catchError(() => {
          this.showRecipientLoadError('external contacts');
          return of<ExternalContact[]>([]);
        }),
      ),
    }).subscribe(({ internalUsers, externalContacts }) => {
      this.internalUsers.set(internalUsers);
      this.externalContacts.set(externalContacts);
      this.recipientOptionsLoaded = true;
      this.fillRecipientSelections();
    });
  }

  private showRecipientLoadError(recipientType: string) {
    this.messageService.add({
      severity: 'error',
      summary: 'Error',
      detail: `Failed to load ${recipientType}`,
    });
  }

  private fillForm() {
    const sourceMail = this.mailData ?? this.replyToMail();

    if (!sourceMail) {
      return;
    }

    this.mailForm.patchValue({
      subject: sourceMail.subject,
      content: this.mailData ? sourceMail.content : '',
    });

    this.attachments.set(this.mailData ? sourceMail.attachments : []);
    this.fillRecipientSelections();
  }

  private fillRecipientSelections() {
    const replyToMail = this.replyToMail();

    if ((!this.mailData && !replyToMail) || !this.recipientOptionsLoaded) {
      return;
    }

    const externalRecipientIds = new Set(
      this.externalContacts().map((contact) => contact.recipientId),
    );
    const splitRecipients = (users: User[]) => ({
      internal: users.filter((user) => !externalRecipientIds.has(user.id)).map((user) => user.id),
      external: users.filter((user) => externalRecipientIds.has(user.id)).map((user) => user.id),
    });
    const to = splitRecipients(this.mailData?.to ?? [replyToMail!.sender]);
    const cc = splitRecipients(this.mailData?.cc ?? []);
    const bcc = splitRecipients(this.mailData?.bcc ?? []);
    const replyTo = splitRecipients(this.mailData?.replyTo ?? []);

    this.selectedToUsers.set(to.internal);
    this.selectedExternalToUsers.set(to.external);
    this.selectedCcUsers.set(cc.internal);
    this.selectedExternalCcUsers.set(cc.external);
    this.selectedBccUsers.set(bcc.internal);
    this.selectedExternalBccUsers.set(bcc.external);
    this.selectedReplyToUsers.set(replyTo.internal);
    this.selectedExternalReplyToUsers.set(replyTo.external);
  }

  onFileSelect(event: FileSelectEvent) {
    this.uploadedFiles.set([...this.uploadedFiles(), ...event.files]);
  }

  onFileRemove(event: FileRemoveEvent) {
    this.uploadedFiles.set(this.uploadedFiles().filter((file) => file !== event.file));
  }

  onExistingFileRemove(attachment: Attachment) {
    this.attachments.set(this.attachments().filter((att) => att.url !== attachment.url));
  }

  private recipientsNotEmpty(): boolean {
    return (
      this.selectedToUsers().length > 0 ||
      this.selectedExternalToUsers().length > 0 ||
      this.selectedCcUsers().length > 0 ||
      this.selectedExternalCcUsers().length > 0 ||
      this.selectedBccUsers().length > 0 ||
      this.selectedExternalBccUsers().length > 0
    );
  }

  private recipientsAreUnique(): boolean {
    const { toIds, ccIds, bccIds } = this.buildMailData();
    const recipientIds = [...toIds, ...ccIds, ...bccIds];
    return recipientIds.length === new Set(recipientIds).size;
  }

  private validateForm(): boolean {
    if (this.mailForm.invalid) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Warning',
        detail: 'Please fill in all required fields',
      });
      return false;
    }

    if (!this.recipientsNotEmpty()) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Warning',
        detail: 'Please select at least one recipient',
      });
      return false;
    }

    if (!this.recipientsAreUnique()) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Warning',
        detail: 'A recipient can only be selected once across To, CC and BCC',
      });
      return false;
    }

    return true;
  }

  private buildMailData(): CreateMail {
    return {
      subject: this.mailForm.get('subject')?.value || '',
      content: this.mailForm.get('content')?.value || '',
      toIds: this.combineRecipientIds(this.selectedToUsers(), this.selectedExternalToUsers()),
      ccIds: this.combineRecipientIds(this.selectedCcUsers(), this.selectedExternalCcUsers()),
      bccIds: this.combineRecipientIds(this.selectedBccUsers(), this.selectedExternalBccUsers()),
      replyToIds: this.combineRecipientIds(
        this.selectedReplyToUsers(),
        this.selectedExternalReplyToUsers(),
      ),
      replyToMailId: this.replyToMailId || undefined,
    };
  }

  private combineRecipientIds(internalIds: string[], externalIds: string[]): string[] {
    const recipientsByEmail = new Map<string, string>();

    internalIds.forEach((id) => {
      const email = this.internalUsers().find((user) => user.id === id)?.email;
      this.addUniqueRecipient(recipientsByEmail, id, email);
    });
    externalIds.forEach((id) => {
      const email = this.externalContacts().find((contact) => contact.recipientId === id)?.email;
      this.addUniqueRecipient(recipientsByEmail, id, email);
    });

    return [...recipientsByEmail.values()];
  }

  private addUniqueRecipient(recipientsByEmail: Map<string, string>, id: string, email?: string) {
    const normalizedEmail = email?.trim().toLowerCase();
    const key = normalizedEmail || `id:${id}`;

    if (!recipientsByEmail.has(key) && ![...recipientsByEmail.values()].includes(id)) {
      recipientsByEmail.set(key, id);
    }
  }

  private buildAttachmentData(): File[] {
    const newAttachments = this.uploadedFiles().map((file) => file);
    const existingAttachments = this.attachments().map((att) =>
      this.blobToFile(att.blob!, att.fileName),
    );
    return [...newAttachments, ...existingAttachments];
  }

  private blobToFile(blob: Blob, filename: string): File {
    return new File([blob], filename, { type: blob.type });
  }

  private handleMailSuccess(message: string, navigateTo: string) {
    this.messageService.add({
      severity: 'success',
      summary: 'Success',
      detail: message,
    });
    this.resetForm();
    this.isLoading.set(false);
    this.router.navigate([navigateTo]);
  }

  private handleMailError(error: HttpErrorResponse, defaultMessage: string) {
    this.isLoading.set(false);
    const errorMessage = error.error?.message || defaultMessage;
    this.messageService.add({
      severity: 'error',
      summary: 'Error',
      detail: errorMessage,
    });
  }

  onSubmit() {
    if (!this.validateForm()) {
      return;
    }

    const mailData = this.buildMailData();
    const attachments = this.buildAttachmentData();
    this.isLoading.set(true);

    if (this.mailData) {
      this.mailsService.updateMail(this.mailData.id, mailData, attachments).subscribe({
        next: () => this.handleMailSuccess('Mail updated successfully', '/mails/drafts'),
        error: (error) => this.handleMailError(error, 'Failed to update mail'),
      });
    } else {
      this.mailsService.createAndSendMail(mailData, attachments).subscribe({
        next: () => this.handleMailSuccess('Mail sent successfully', '/mails/sent'),
        error: (error) => this.handleMailError(error, 'Failed to send mail'),
      });
    }
  }

  onSaveDraft() {
    if (!this.validateForm()) {
      return;
    }

    const mailData = this.buildMailData();
    const attachments = this.buildAttachmentData();
    this.isLoading.set(true);

    this.mailsService.createDraft(mailData, attachments).subscribe({
      next: () => this.handleMailSuccess('Mail saved as draft', '/mails/drafts'),
      error: (error) => this.handleMailError(error, 'Failed to save draft'),
    });
  }

  resetForm() {
    this.mailForm.reset();
    this.selectedToUsers.set([]);
    this.selectedCcUsers.set([]);
    this.selectedBccUsers.set([]);
    this.selectedReplyToUsers.set([]);
    this.selectedExternalToUsers.set([]);
    this.selectedExternalCcUsers.set([]);
    this.selectedExternalBccUsers.set([]);
    this.selectedExternalReplyToUsers.set([]);
    this.uploadedFiles.set([]);

    if (this.replyToMail()) {
      this.fillForm();
    }
  }

  protected readonly isImageAttachment = isImageAttachment;
}
