/**
 * Privacy notice (DPDP Act 2023, section 5; DPDP Rules 2025, rule 3): what data, why, who gets it and how to withdraw,
 * use your rights or complain. Shown before we ask for consent (account.html) and on privacy-notice.html.
 * When the meaning of this text changes, raise LegalService.NOTICE_VERSION so customers are shown it again.
 * The owner can replace or add a language in the admin (Data protection).
 */
(function () {
  const LANGS = { en: 'English', hi: 'हिन्दी', or: 'ଓଡ଼ିଆ', as: 'অসমীয়া', bn: 'বাংলা', brx: 'बर’', doi: 'डोगरी', gu: 'ગુજરાતી', kn: 'ಕನ್ನಡ',
    ks: 'کٲشُر', kok: 'कोंकणी', mai: 'मैथिली', ml: 'മലയാളം', mni: 'মৈতৈলোন্', mr: 'मराठी', ne: 'नेपाली', pa: 'ਪੰਜਾਬੀ', sa: 'संस्कृतम्',
    sat: 'ᱥᱟᱱᱛᱟᱲᱤ', sd: 'سنڌي', ta: 'தமிழ்', te: 'తెలుగు', ur: 'اردو' };

  const TEXT = {
    en: {
      lead: 'Bapi Digital asks for your consent to use the details below. You can say no, but then we cannot open an account for you.',
      cols: ['Your data', 'Why we need it'],
      rows: [
        ['Name, email and password', 'To open your account and sign you in. Your password is stored scrambled, so we cannot read it.'],
        ['Mobile number and address', 'To deliver your order, or to tell you it is ready to collect.'],
        ['What you order, payment status, invoices and returns', 'To pack, deliver, invoice, refund and support the photo products, prints, clothes and studio items you buy, and to meet tax law. We never see your card, UPI or bank details.'],
        ['Complaints and messages', 'To answer you.'],
        ['Sign-in times, IP address and the consents you give', 'To keep accounts safe and to prove what you agreed to.'],
        ['Email and mobile number, for offers', 'Only if you tick the separate box for offers.'],
      ],
      shareH: 'Who else gets it',
      share: 'Only the services we need to run the store, and the courier who delivers your order. Some of them may keep data on computers outside India. We do not sell your data.',
      keepH: 'How long we keep it',
      keep: ['While your account is open. Your personal details are removed from an order {orderYears} years after you place it.',
        'If you close your account or withdraw consent, we close it after {grace} days. We then lock your details away for one year from your last activity, as the DPDP Rules require, and erase them.',
        'Invoices are kept as long as tax law requires.'],
      rightsH: 'Your choices',
      rights: ['Withdraw consent: open My account, then Privacy & data, and untick the same box. We still complete orders you have already placed.',
        'See, download, correct or erase your data, or name someone to act for you if you die or cannot act yourself: My account.',
        'Complain to us on the Grievance page. We reply within 30 days.',
        'If you are not satisfied, you can complain to the Data Protection Board of India.'],
      board: 'Open the Board’s complaint page',
      contactH: 'Questions about your data', noContact: 'Write to us on the Grievance page and choose “My personal data”.',
      child: 'Accounts are only for people aged 18 or older. A parent can order for a child with their own account.',
      adult: 'I am 18 or older.',
      data: 'I agree that Bapi Digital may use my data as this notice describes, for my account and orders.',
      marketing: 'Send me offers and news by email, SMS or WhatsApp (optional).',
    },
    hi: {
      lead: 'बापी डिजिटल नीचे दी गई जानकारी का उपयोग करने के लिए आपकी सहमति माँगता है। आप मना कर सकते हैं, लेकिन तब हम आपका खाता नहीं खोल पाएँगे।',
      cols: ['आपका डेटा', 'हमें इसकी ज़रूरत क्यों है'],
      rows: [
        ['नाम, ईमेल और पासवर्ड', 'आपका खाता खोलने और साइन इन कराने के लिए। पासवर्ड बदले हुए रूप में रखा जाता है, इसलिए हम उसे पढ़ नहीं सकते।'],
        ['मोबाइल नंबर और पता', 'आपका ऑर्डर पहुँचाने के लिए, या यह बताने के लिए कि वह लेने के लिए तैयार है।'],
        ['आपके ऑर्डर, भुगतान की स्थिति, बिल और वापसी', 'आपके खरीदे फ़ोटो उत्पाद, प्रिंट, कपड़े और स्टूडियो सामान को पैक करने, पहुँचाने, बिल बनाने, पैसे लौटाने और सहायता देने के लिए, और कर कानून के पालन के लिए। हम आपके कार्ड, UPI या बैंक का विवरण कभी नहीं देखते।'],
        ['शिकायतें और संदेश', 'आपको जवाब देने के लिए।'],
        ['साइन इन का समय, IP पता और आपकी दी हुई सहमतियाँ', 'खातों को सुरक्षित रखने और यह साबित करने के लिए कि आपने किस बात पर सहमति दी।'],
        ['ऑफ़र के लिए ईमेल और मोबाइल नंबर', 'केवल तब, जब आप ऑफ़र वाला अलग बॉक्स चुनें।'],
      ],
      shareH: 'यह और किसे मिलता है',
      share: 'केवल उन सेवाओं को जो स्टोर चलाने के लिए ज़रूरी हैं, और उस कूरियर को जो आपका ऑर्डर पहुँचाता है। इनमें से कुछ सेवाएँ डेटा भारत के बाहर रख सकती हैं। हम आपका डेटा नहीं बेचते।',
      keepH: 'हम इसे कब तक रखते हैं',
      keep: ['जब तक आपका खाता खुला है। ऑर्डर देने के {orderYears} साल बाद उस ऑर्डर से आपका निजी विवरण हटा दिया जाता है।',
        'यदि आप खाता बंद करते हैं या सहमति वापस लेते हैं, तो हम {grace} दिन बाद खाता बंद कर देते हैं। फिर DPDP नियमों के अनुसार आपका विवरण आपकी आख़िरी गतिविधि से एक साल तक अलग और बंद रखा जाता है, और उसके बाद मिटा दिया जाता है।',
        'बिल उतने समय तक रखे जाते हैं जितना कर कानून माँगता है।'],
      rightsH: 'आपके विकल्प',
      rights: ['सहमति वापस लें: मेरा खाता (My account) में Privacy & data खोलें और वही बॉक्स हटा दें। पहले से दिए गए ऑर्डर हम फिर भी पूरे करेंगे।',
        'अपना डेटा देखें, डाउनलोड करें, सुधारें या मिटवाएँ, या किसी को नामित करें जो आपकी मृत्यु या असमर्थता में आपकी ओर से काम करे: मेरा खाता (My account)।',
        'शिकायत (Grievance) पेज पर हमसे शिकायत करें। हम 30 दिनों के भीतर जवाब देते हैं।',
        'यदि आप संतुष्ट नहीं हैं, तो आप भारतीय डेटा संरक्षण बोर्ड (Data Protection Board of India) से शिकायत कर सकते हैं।'],
      board: 'बोर्ड का शिकायत पेज खोलें',
      contactH: 'आपके डेटा के बारे में सवाल', noContact: 'शिकायत (Grievance) पेज पर हमें लिखें और “My personal data” चुनें।',
      child: 'खाते केवल 18 वर्ष या उससे अधिक उम्र के लोगों के लिए हैं। माता-पिता अपने खाते से बच्चे के लिए ऑर्डर कर सकते हैं।',
      adult: 'मेरी उम्र 18 वर्ष या उससे अधिक है।',
      data: 'मैं सहमति देता/देती हूँ कि बापी डिजिटल इस सूचना के अनुसार मेरे खाते और ऑर्डर के लिए मेरे डेटा का उपयोग करे।',
      marketing: 'मुझे ईमेल, SMS या WhatsApp पर ऑफ़र और समाचार भेजें (वैकल्पिक)।',
    },
    or: {
      lead: 'ବାପି ଡିଜିଟାଲ ତଳେ ଦିଆଯାଇଥିବା ତଥ୍ୟ ବ୍ୟବହାର କରିବା ପାଇଁ ଆପଣଙ୍କ ସମ୍ମତି ମାଗୁଛି। ଆପଣ ମନା କରିପାରନ୍ତି, କିନ୍ତୁ ତାହେଲେ ଆମେ ଆପଣଙ୍କ ଖାତା ଖୋଲିପାରିବୁ ନାହିଁ।',
      cols: ['ଆପଣଙ୍କ ତଥ୍ୟ', 'ଏହା କାହିଁକି ଦରକାର'],
      rows: [
        ['ନାମ, ଇମେଲ ଓ ପାସୱାର୍ଡ', 'ଆପଣଙ୍କ ଖାତା ଖୋଲିବା ଓ ସାଇନ ଇନ କରାଇବା ପାଇଁ। ପାସୱାର୍ଡ ବଦଳାଯାଇଥିବା ରୂପରେ ରଖାଯାଏ, ତେଣୁ ଆମେ ତାହା ପଢ଼ିପାରିବୁ ନାହିଁ।'],
        ['ମୋବାଇଲ ନମ୍ବର ଓ ଠିକଣା', 'ଆପଣଙ୍କ ଅର୍ଡର ପହଞ୍ଚାଇବା ପାଇଁ, କିମ୍ବା ତାହା ନେବା ପାଇଁ ପ୍ରସ୍ତୁତ ବୋଲି ଜଣାଇବା ପାଇଁ।'],
        ['ଆପଣଙ୍କ ଅର୍ଡର, ପେମେଣ୍ଟ ସ୍ଥିତି, ବିଲ ଓ ଫେରସ୍ତ', 'ଆପଣ କିଣୁଥିବା ଫଟୋ ସାମଗ୍ରୀ, ପ୍ରିଣ୍ଟ, ପୋଷାକ ଓ ଷ୍ଟୁଡିଓ ସାମଗ୍ରୀ ପ୍ୟାକ କରିବା, ପହଞ୍ଚାଇବା, ବିଲ କରିବା, ଟଙ୍କା ଫେରାଇବା ଓ ସହାୟତା କରିବା ପାଇଁ, ଏବଂ କର ଆଇନ ମାନିବା ପାଇଁ। ଆମେ ଆପଣଙ୍କ କାର୍ଡ, UPI କିମ୍ବା ବ୍ୟାଙ୍କ ବିବରଣୀ କେବେ ଦେଖୁନାହୁଁ।'],
        ['ଅଭିଯୋଗ ଓ ବାର୍ତ୍ତା', 'ଆପଣଙ୍କୁ ଉତ୍ତର ଦେବା ପାଇଁ।'],
        ['ସାଇନ ଇନ ସମୟ, IP ଠିକଣା ଓ ଆପଣ ଦେଇଥିବା ସମ୍ମତି', 'ଖାତାକୁ ସୁରକ୍ଷିତ ରଖିବା ଓ ଆପଣ କେଉଁଥିରେ ସମ୍ମତ ହୋଇଥିଲେ ତାହା ପ୍ରମାଣ କରିବା ପାଇଁ।'],
        ['ଅଫର ପାଇଁ ଇମେଲ ଓ ମୋବାଇଲ ନମ୍ବର', 'କେବଳ ଆପଣ ଅଫର ପାଇଁ ଥିବା ଅଲଗା ବାକ୍ସ ବାଛିଲେ।'],
      ],
      shareH: 'ଏହା ଆଉ କାହାକୁ ମିଳେ',
      share: 'କେବଳ ଷ୍ଟୋର ଚଲାଇବା ପାଇଁ ଦରକାରୀ ସେବାଗୁଡ଼ିକୁ, ଏବଂ ଆପଣଙ୍କ ଅର୍ଡର ପହଞ୍ଚାଉଥିବା କୁରିଅରକୁ। ସେମାନଙ୍କ ମଧ୍ୟରୁ କେତେକ ଭାରତ ବାହାରେ ତଥ୍ୟ ରଖିପାରନ୍ତି। ଆମେ ଆପଣଙ୍କ ତଥ୍ୟ ବିକ୍ରି କରୁନାହୁଁ।',
      keepH: 'ଆମେ ଏହାକୁ କେତେ ଦିନ ରଖୁ',
      keep: ['ଆପଣଙ୍କ ଖାତା ଖୋଲା ଥିବା ପର୍ଯ୍ୟନ୍ତ। ଅର୍ଡର ଦେବାର {orderYears} ବର୍ଷ ପରେ ସେହି ଅର୍ଡରରୁ ଆପଣଙ୍କ ବ୍ୟକ୍ତିଗତ ବିବରଣୀ ହଟାଯାଏ।',
        'ଆପଣ ଖାତା ବନ୍ଦ କଲେ କିମ୍ବା ସମ୍ମତି ଫେରାଇ ନେଲେ, ଆମେ {grace} ଦିନ ପରେ ଖାତା ବନ୍ଦ କରୁ। ତା’ପରେ DPDP ନିୟମ ଅନୁସାରେ ଆପଣଙ୍କ ଶେଷ କାର୍ଯ୍ୟକଳାପଠାରୁ ଏକ ବର୍ଷ ପର୍ଯ୍ୟନ୍ତ ବିବରଣୀକୁ ଅଲଗା ଓ ବନ୍ଦ ରଖାଯାଏ, ଏବଂ ତା’ପରେ ଲିଭାଇ ଦିଆଯାଏ।',
        'କର ଆଇନ ଯେତେ ଦିନ କହେ, ବିଲ ସେତେ ଦିନ ରଖାଯାଏ।'],
      rightsH: 'ଆପଣଙ୍କ ବିକଳ୍ପ',
      rights: ['ସମ୍ମତି ଫେରାଇ ନିଅନ୍ତୁ: ମୋ ଖାତା (My account) ରେ Privacy & data ଖୋଲନ୍ତୁ ଓ ସେହି ବାକ୍ସରୁ ଟିକ୍ ହଟାନ୍ତୁ। ଆଗରୁ ଦେଇଥିବା ଅର୍ଡର ଆମେ ତଥାପି ପୂରା କରିବୁ।',
        'ଆପଣଙ୍କ ତଥ୍ୟ ଦେଖନ୍ତୁ, ଡାଉନଲୋଡ କରନ୍ତୁ, ସୁଧାରନ୍ତୁ କିମ୍ବା ଲିଭାନ୍ତୁ, କିମ୍ବା ଆପଣଙ୍କ ମୃତ୍ୟୁ ବା ଅକ୍ଷମତା ବେଳେ ଆପଣଙ୍କ ପାଇଁ କାମ କରିବାକୁ କାହାକୁ ମନୋନୀତ କରନ୍ତୁ: ମୋ ଖାତା (My account)।',
        'ଅଭିଯୋଗ (Grievance) ପୃଷ୍ଠାରେ ଆମକୁ ଅଭିଯୋଗ କରନ୍ତୁ। ଆମେ 30 ଦିନ ମଧ୍ୟରେ ଉତ୍ତର ଦେଉ।',
        'ଆପଣ ସନ୍ତୁଷ୍ଟ ନହେଲେ, ଭାରତୀୟ ଡାଟା ସୁରକ୍ଷା ବୋର୍ଡ (Data Protection Board of India) ରେ ଅଭିଯୋଗ କରିପାରିବେ।'],
      board: 'ବୋର୍ଡର ଅଭିଯୋଗ ପୃଷ୍ଠା ଖୋଲନ୍ତୁ',
      contactH: 'ଆପଣଙ୍କ ତଥ୍ୟ ବିଷୟରେ ପ୍ରଶ୍ନ', noContact: 'ଅଭିଯୋଗ (Grievance) ପୃଷ୍ଠାରେ ଆମକୁ ଲେଖନ୍ତୁ ଓ “My personal data” ବାଛନ୍ତୁ।',
      child: 'ଖାତା କେବଳ 18 ବର୍ଷ କିମ୍ବା ତା’ଠାରୁ ଅଧିକ ବୟସର ଲୋକଙ୍କ ପାଇଁ। ପିତାମାତା ନିଜ ଖାତାରୁ ପିଲାଙ୍କ ପାଇଁ ଅର୍ଡର କରିପାରିବେ।',
      adult: 'ମୋର ବୟସ 18 ବର୍ଷ କିମ୍ବା ତା’ଠାରୁ ଅଧିକ।',
      data: 'ମୁଁ ସମ୍ମତି ଦେଉଛି ଯେ ବାପି ଡିଜିଟାଲ ଏହି ସୂଚନା ଅନୁସାରେ ମୋ ଖାତା ଓ ଅର୍ଡର ପାଇଁ ମୋ ତଥ୍ୟ ବ୍ୟବହାର କରିପାରିବ।',
      marketing: 'ମୋତେ ଇମେଲ, SMS କିମ୍ବା WhatsApp ରେ ଅଫର ଓ ଖବର ପଠାନ୍ତୁ (ଇଚ୍ଛାଧୀନ)।',
    },
  };

  let info = null;
  const load = () => (info ||= API.legal.notice().catch(() => { info = null; return {}; }));
  const esc = escapeHtml;
  const list = (items) => `<ul>${items.map(i => `<li>${i}</li>`).join('')}</ul>`;
  const contactHtml = (c) => [c.name && esc(c.name), c.email && `<a href="mailto:${esc(c.email)}">${esc(c.email)}</a>`, c.phone && `<a href="tel:${esc(c.phone)}">${esc(c.phone)}</a>`].filter(Boolean).join(', ');

  function body(lang, d) {
    const own = (d.translations || {})[lang], t = TEXT[lang] || TEXT.en;
    const fill = (s) => esc(s).replace('{grace}', d.deletionGraceDays ?? 15).replace('{orderYears}', Math.round((d.orderRetentionDays ?? 2920) / 365));
    const services = (d.processors || []).length ? list(d.processors.map(p => `<strong>${esc(p.name)}</strong>: ${esc(p.purpose)}${p.location ? ` (${esc(p.location)})` : ''}`)) : '';
    const c = d.contact || {}, hasContact = c.email || c.phone;
    const contact = `<h3>${t.contactH}</h3><p>${hasContact ? contactHtml(c) : `<a href="grievance.html">${esc(t.noContact)}</a>`}</p>`;
    const board = d.boardUrl ? `<p><a href="${esc(d.boardUrl)}" target="_blank" rel="noopener">${esc(t.board)}</a></p>` : '';
    if (own) return own.split(/\n\s*\n/).map(b => /^##\s+/.test(b) ? `<h3>${esc(b.replace(/^##\s+/, ''))}</h3>` : `<p>${esc(b).replace(/\n/g, '<br>')}</p>`).join('') + services + board + contact;
    return `<p>${fill(t.lead)}</p>
      <table class="data-table"><thead><tr>${t.cols.map(x => `<th scope="col">${x}</th>`).join('')}</tr></thead><tbody>
        ${t.rows.map(([a, b]) => `<tr><td><strong>${a}</strong></td><td>${b}</td></tr>`).join('')}</tbody></table>
      <h3>${t.shareH}</h3><p>${t.share}</p>${services}
      <h3>${t.keepH}</h3>${list(t.keep.map(fill))}
      <h3>${t.rightsH}</h3>${list(t.rights.map(esc))}${board}
      ${contact}<p>${t.child}</p>`;
  }

  /** Draws the notice with a language menu into el. onLang(texts) runs for every language shown. */
  async function render(el, onLang) {
    const d = await load();
    const langs = Object.keys(LANGS).filter(l => TEXT[l] || (d.translations || {})[l]);
    let lang = localStorage.getItem('bapi_lang');
    if (!langs.includes(lang)) lang = 'en';
    el.innerHTML = `<div class="notice-lang"><label>Language <select class="form-control">${langs.map(l => `<option value="${l}" ${l === lang ? 'selected' : ''}>${LANGS[l]}</option>`).join('')}</select></label></div>
      <div class="notice-body" tabindex="0" role="region" aria-label="Privacy notice"></div>`;
    const show = () => {
      const box = el.querySelector('.notice-body');
      box.lang = lang;
      box.dir = ['ur', 'ks', 'sd'].includes(lang) ? 'rtl' : 'ltr';
      box.innerHTML = body(lang, d);
      PrivacyNotice.lang = lang;
      if (onLang) onLang(TEXT[lang] || TEXT.en, lang);
    };
    el.querySelector('select').onchange = (e) => { lang = e.target.value; localStorage.setItem('bapi_lang', lang); show(); };
    show();
  }

  window.PrivacyNotice = { render, contactHtml, LANGS, builtIn: Object.keys(TEXT), lang: 'en' };
  document.addEventListener('DOMContentLoaded', () => { const el = document.getElementById('privacyNotice'); if (el) render(el); });
})();
