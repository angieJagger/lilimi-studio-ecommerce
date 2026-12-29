import { Component, RESPONSE_INIT } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Meta } from '@angular/platform-browser';
import { ErrorResponse, injectErrorResponse } from './error-response';

@Component({ template: '' })
class ErrorResponseHost {
  readonly errorResponse: ErrorResponse = injectErrorResponse();
}

describe('injectErrorResponse', () => {
  let responseInit: ResponseInit;
  let meta: Meta;

  beforeEach(() => {
    responseInit = { status: 200, headers: new Headers({ 'Content-Type': 'text/html' }) };

    TestBed.configureTestingModule({
      providers: [{ provide: RESPONSE_INIT, useValue: responseInit }],
    });

    meta = TestBed.inject(Meta);
    meta.removeTag("name='robots'");
  });

  it('should set the status, disable caching and hide the page from search engines', () => {
    const fixture = TestBed.createComponent(ErrorResponseHost);

    fixture.componentInstance.errorResponse.mark(503);

    const headers = new Headers(responseInit.headers);

    expect(responseInit.status).toBe(503);
    expect(headers.get('Cache-Control')).toBe('no-store');
    expect(headers.get('Content-Type')).toBe('text/html');
    expect(meta.getTag("name='robots'")?.content).toBe('noindex');
  });

  it('should remove its noindex when the page is left', () => {
    const fixture = TestBed.createComponent(ErrorResponseHost);

    fixture.componentInstance.errorResponse.mark(404);
    fixture.destroy();

    expect(meta.getTag("name='robots'")).toBeNull();
  });

  it('should not restore noindex rendered by an error page on the server', () => {
    meta.addTag({ name: 'robots', content: 'noindex', 'data-error-response': '' });
    const fixture = TestBed.createComponent(ErrorResponseHost);

    fixture.componentInstance.errorResponse.mark(404);
    fixture.destroy();

    expect(meta.getTag("name='robots'")).toBeNull();
  });

  it('should restore a robots tag set by another part of the app', () => {
    meta.addTag({ name: 'robots', content: 'index, follow' });
    const fixture = TestBed.createComponent(ErrorResponseHost);

    fixture.componentInstance.errorResponse.mark(404);
    fixture.componentInstance.errorResponse.mark(404);
    expect(meta.getTag("name='robots'")?.content).toBe('noindex');

    fixture.componentInstance.errorResponse.clear();
    expect(meta.getTag("name='robots'")?.content).toBe('index, follow');

    fixture.destroy();
    expect(meta.getTag("name='robots'")?.content).toBe('index, follow');
  });
});
