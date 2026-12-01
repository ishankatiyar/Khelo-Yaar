// HISTORICAL/RETIRED: generated the Sanskrit stotra seed under the old KRISHNA/RADHA/RAM/HANUMAN/SHIV/TRADITIONAL
// category scheme. That corpus and those categories were removed by V3__replace_bhakti_categories.sql; the current
// seed is backend/data/questions.json + V4__praandhan_seed.sql. Do NOT run this script — it targets a schema that
// no longer exists and would produce rows the category CHECK constraint rejects. Kept for history; see SOURCES.md.
// Editorial source fragments from pre-modern compositions; see backend/data/SOURCES.md.
// Distractors are other genuine continuations, not invented devotional verses.
import { createHash } from 'node:crypto';
import { mkdirSync, writeFileSync } from 'node:fs';

const sources = [
  { title: 'Rama Raksha Stotra', author: 'Traditionally attributed to Budha Kaushika; Wikisource contributors', category: 'RAM', url: 'https://sa.wikisource.org/w/index.php?title=रामरक्षास्तोत्रम्&oldid=403980', rows: [
    ['1','चरितं रघुनाथस्य','शतकोटिप्रविस्तरम्'],
    ['2','ध्यात्वा नीलोत्पलश्यामं','रामं राजीवलोचनम्'],
    ['4','शिरो मे राघवः पातु','भालं दशरथात्मजः'],
    ['8','सुग्रीवेशः कटी पातु','सक्थिनी हनुमत्प्रभुः'],
    ['8','ऊरू रघूत्तमः पातु','रक्षःकुलविनाशकृत्'],
    ['10','एतां रामबलोपेतां रक्षां यः सुकृती पठेत्','स चिरायुः सुखी पुत्री विजयी विनयी भवेत्'],
    ['12','रामेति रामभद्रेति रामचन्द्रेति वा स्मरन्','नरो न लिप्यते पापैर्भुक्तिं मुक्तिं च विन्दति'],
    ['13','जगज्जैत्रैकमन्त्रेण रामनामाभिरक्षितम्','यः कण्ठे धारयेत्तस्य करस्थाः सर्वसिद्धयः'],
    ['14','वज्रपञ्जरनामेदं यो रामकवचं स्मरेत्','अव्याहताज्ञः सर्वत्र लभते जयमङ्गलम्'],
    ['15','आदिष्टवान् यथा स्वप्ने रामरक्षामिमां हरः','तथा लिखितवान् प्रातः प्रबुद्धो बुधकौशिकः'],
    ['16','आरामः कल्पवृक्षाणां','विरामः सकलापदाम्'],
    ['16','अभिरामस्त्रिलोकानां','रामः श्रीमान् स नः प्रभुः'],
    ['17','तरुणौ रूपसंपन्नौ','सुकुमारौ महाबलौ'],
    ['22','रामो दाशरथिः शूरो','लक्ष्मणानुचरो बली'],
    ['26','रामं लक्ष्मणपूर्वजं रघुवरं सीतापतिं सुन्दरं','काकुत्स्थं करुणार्णवं गुणनिधिं विप्रप्रियं धार्मिकम्'],
    ['27','रामाय रामभद्राय रामचंद्राय वेधसे','रघुनाथाय नाथाय सीतायाः पतये नमः'],
    ['28','श्रीराम राम रघुनन्दन राम राम','श्रीराम राम भरताग्रज राम राम'],
    ['28','श्रीराम राम रणकर्कश राम राम','श्रीराम राम शरणं भव राम राम'],
    ['29','श्रीरामचन्द्रचरणौ मनसा स्मरामि','श्रीरामचन्द्रचरणौ वचसा गृणामि'],
    ['29','श्रीरामचन्द्रचरणौ शिरसा नमामि','श्रीरामचन्द्रचरणौ शरणं प्रपद्ये'],
    ['31','दक्षिणे लक्ष्मणो यस्य वामे तु जनकात्मजा','पुरतो मारुतिर्यस्य तं वन्दे रघुनन्दनम्'],
    ['34','कूजन्तं रामरामेति मधुरं मधुराक्षरम्','आरुह्य कविताशाखां वन्दे वाल्मीकिकोकिलम्'],
    ['35','आपदामपहर्तारं दातारं सर्वसंपदाम्','लोकाभिरामं श्रीरामं भूयो भूयो नमाम्यहम्'],
    ['36','भर्जनं भवबीजानामर्जनं सुखसंपदाम्','तर्जनं यमदूतानां रामरामेति गर्जनम्'],
  ]},
  { title: 'Achyutashtakam', author: 'Traditionally attributed to Adi Shankara; Wikisource contributors', category: 'KRISHNA', url: 'https://sa.wikisource.org/w/index.php?title=अच्युताष्टकम्&oldid=369168', rows: [
    ['1','अच्युतं केशवं','रामनारायणं'],
    ['1','कृष्णदामोदरं','वासुदेवं हरिम्'],
    ['1','श्रीधरं माधवं','गोपिकावल्लभं'],
    ['1','जानकीनायकं','रामचन्द्रं भजे'],
    ['2','अच्युतं केशवं सत्यभामाधवं','माधवं श्रीधरं राधिकाराधितम्'],
    ['2','इन्दिरामन्दिरं','चेतसा सुन्दरं'],
    ['2','देवकीनन्दनं','नन्दनं संदधे'],
    ['3','विष्णवे जिष्णवे','शङ्खिने चक्रिणे'],
    ['3','कंसविध्वंसिने','वंशिने ते नमः'],
    ['4','कृष्ण गोविन्द हे राम नारायण','श्रीपते वासुदेवाजित श्रीनिधे'],
    ['4','अच्युतानन्त हे माधवाधोक्षज','द्वारकानायक द्रौपदीरक्षक'],
    ['6','पूतनाकोपकः सूरजाखेलनो','बालगोपालकः पातु माम् सर्वदा'],
    ['8','कुञ्चितैः कुन्तलैर्भ्राजमानाननं','रत्नमौलिं लसत् कुण्डलं गण्डयोः'],
    ['8','हारकेयूरकं कङ्कणप्रोज्ज्वलं','किङ्किणीमञ्जुलं श्यामलं तं भजे'],
  ]},
  { title: 'Shiva Panchakshara Stotra', author: 'Traditionally attributed to Adi Shankara; 1910 edition, Wikisource contributors', category: 'SHIV', url: 'https://sa.wikisource.org/w/index.php?title=शिवपञ्चाक्षरस्तोत्रम्&oldid=289329', rows: [
    ['1','भस्माङ्गरागाय','महेश्वराय'],
    ['1','नित्याय शुद्धाय','दिगम्बराय'],
    ['1','तस्मै नकाराय','नमः शिवाय'],
    ['2','मन्दाकिनीसलिलचन्दनचर्चिताय','नन्दीश्वरप्रमथनाथमहेश्वराय'],
    ['2','मन्दारमुख्यबहुपुष्पसुपूजिताय','तस्मै मकारमहिताय नमः शिवाय'],
    ['3','श्रीनीलकण्ठाय','वृषध्वजाय'],
    ['3','श्रीनीलकण्ठाय वृषध्वजाय','तस्मै शिकाराय नमः शिवाय'],
    ['5','यक्षस्वरूपाय','जटाधराय'],
    ['5','पिनाकहस्ताय','सनातनाय'],
    ['5','यक्षस्वरूपाय जटाधराय','पिनाकहस्ताय सनातनाय'],
  ]},
  { title: 'Madhurashtakam', author: 'Vallabhacharya (1479–1531); Wikisource contributors', category: 'KRISHNA', url: 'https://sa.wikisource.org/w/index.php?title=मधुराष्टकम्&oldid=415340', rows: [
    ['1','अधरं मधुरं','वदनं मधुरं'],
    ['1','नयनं मधुरं','हसितं मधुरम्'],
    ['2','चलितं मधुरं','भ्रमितं मधुरं'],
    ['3','पाणिर्मधुरः','पादौ मधुरौ'],
    ['3','नृत्यं मधुरं','सख्यं मधुरं'],
    ['4','गीतं मधुरं','पीतं मधुरं'],
    ['4','भुक्तं मधुरं','सुप्तं मधुरम्'],
    ['4','रूपं मधुरं','तिलकं मधुरं'],
    ['6','गुञ्जा मधुरा','माला मधुरा'],
    ['6','यमुना मधुरा','वीची मधुरा'],
    ['6','सलिलं मधुरं','कमलं मधुरं'],
    ['8','गोपा मधुरा','गावो मधुरा'],
  ]},
];
const uuid = text => { const h=createHash('sha256').update(text).digest('hex');return `${h.slice(0,8)}-${h.slice(8,12)}-4${h.slice(13,16)}-a${h.slice(17,20)}-${h.slice(20,32)}`; };
const dataset = sources.flatMap(source => source.rows.map(([verse,prompt,answer],index)=>{
  const id=uuid(source.title+prompt);
  const distractors=[...new Set(source.rows.map(r=>r[2]))].filter(s=>s!==answer).slice(index%4,index%4+3);
  if(distractors.length!==3)throw new Error('Insufficient distractors');
  return {id,text:prompt+' …',category:source.category,difficulty:['EASY','MEDIUM','HARD'][index%3],
    explanation:`Continuation from ${source.title}, verse ${verse}. Wording follows the linked source edition; other recitation variants may exist.`,
    sourceTitle:source.title,sourceAuthor:source.author,sourceReference:source.url+`#verse-${verse}`,rightsStatus:'CC_BY_SA_4_0',language:'sa',
    options:[answer,...distractors].map((text,i)=>({id:uuid(id+text),text,correct:i===0}))};
}));
if(dataset.length<60 || new Set(dataset.map(q=>q.text)).size!==dataset.length)throw new Error('Seed count/uniqueness failure');
mkdirSync('backend/data',{recursive:true});
writeFileSync('backend/data/questions.json',JSON.stringify(dataset,null,2)+'\n');
const sql=s=>`'${String(s).replaceAll("'","''")}'`;
const statements=dataset.flatMap(q=>[
  `INSERT INTO bhajan_questions(id,question_text,category,difficulty,explanation,source_title,source_author,source_reference,rights_status,language) VALUES(${[q.id,q.text,q.category,q.difficulty,q.explanation,q.sourceTitle,q.sourceAuthor,q.sourceReference,q.rightsStatus,q.language].map(sql).join(',')});`,
  ...q.options.map((o,i)=>`INSERT INTO bhajan_question_options(id,question_id,option_text,is_correct,display_order) VALUES(${sql(o.id)},${sql(q.id)},${sql(o.text)},${o.correct},${i});`),
]);
writeFileSync('backend/src/main/resources/db/migration/V2__verified_development_questions.sql','-- Generated from backend/data/questions.json. Do not edit an applied migration.\n'+statements.join('\n')+'\n');
console.log(`Generated ${dataset.length} source-attributed questions.`);
