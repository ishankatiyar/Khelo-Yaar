import { createElement as h } from "react";

/** Only a tiny, trusted display grammar; no HTML/LaTeX injection or floating-point formatting. */
export function MathExpression({text}:{text:string}){
  return <span className="mm-expression" role="math" aria-label={text}>{text.split(/(\d+\/\d+|[√∛]\d+|\d+[²³])/g).map((part,i)=>{
    if(/^\d+\/\d+$/.test(part)){const [n,d]=part.split("/");return h("math",{key:i,xmlns:"http://www.w3.org/1998/Math/MathML"},h("mfrac",{},h("mn",{},n),h("mn",{},d)));}
    if(/^[√∛]\d+$/.test(part))return h("math",{key:i,xmlns:"http://www.w3.org/1998/Math/MathML"},part[0]==="√"?h("msqrt",{},h("mn",{},part.slice(1))):h("mroot",{},h("mn",{},part.slice(1)),h("mn",{},"3")));
    if(/^\d+[²³]$/.test(part))return h("math",{key:i,xmlns:"http://www.w3.org/1998/Math/MathML"},h("msup",{},h("mn",{},part.slice(0,-1)),h("mn",{},part.endsWith("²")?"2":"3")));
    return <span key={i}>{part}</span>;
  })}</span>;
}
